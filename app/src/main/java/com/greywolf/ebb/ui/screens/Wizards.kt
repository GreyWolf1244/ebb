package com.greywolf.ebb.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.FocusPreset
import com.greywolf.ebb.data.InstalledApp
import com.greywolf.ebb.data.Schedule
import com.greywolf.ebb.data.Settings
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*
import kotlin.math.roundToInt

val SESSION_VALUES = listOf(5, 10, 15, 20, 25, 30, 40, 45, 60, 75, 90, 105, 120)
val BREAK_VALUES = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 300)
val LIMIT_VALUES = (15..180 step 5).toList()
val WAIT_VALUES = listOf(15, 30, 60, 120, 300)

@Composable
fun ListSlider(title: String, values: List<Int>, value: Int, fmt: (Int) -> String, sub: String? = null, onChange: (Int) -> Unit) {
    val idx = values.indexOfFirst { it >= value }.let { if (it < 0) values.lastIndex else it }
    SliderCard(title, fmt(values[idx]), sub, idx / (values.size - 1f), { f -> onChange(values[(f * (values.size - 1)).roundToInt()]) },
        fmt(values.first()), fmt(values.last()), values.size - 1)
}

fun shortRange(from: Int, until: Int): String {
    val a = Fmt.clock(from).replace(":00", "")
    val b = Fmt.clock(until).replace(":00", "")
    return if (a.takeLast(2) == b.takeLast(2)) a.dropLast(3) + "–" + b else "$a–$b"
}

fun activeLabel(r: LockRule): String = when (r.whenMode) {
    WhenMode.ALWAYS -> "Always"
    WhenMode.SCHEDULE -> "${Days.label(r.days)} ${shortRange(r.fromMin, r.untilMin)}"
    WhenMode.OVER_LIMIT -> "After ${Fmt.minutes(r.limitMin)} a day"
}

fun styleName(s: LockStyle) = when (s) { LockStyle.BREATHER -> "Breather"; LockStyle.PAUSE -> "Pause + one more minute"; LockStyle.HARD -> "Hard lock" }

// ======================= LOCK SETUP =======================
@Composable
fun LockWizard(
    appLabel: String,
    initial: LockRule,
    isEdit: Boolean,
    queuedNote: String?,
    estimate: suspend (LockRule) -> String?,
    onClose: () -> Unit,
    onSave: (LockRule) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var r by remember { mutableStateOf(initial) }
    var step by rememberSaveable { mutableIntStateOf(if (isEdit) 99 else 0) }
    val steps = when (r.style) {
        LockStyle.BREATHER -> listOf("style", "breather", "when", "review")
        LockStyle.PAUSE -> listOf("style", "limit", "extras", "when", "review")
        LockStyle.HARD -> listOf("style", "exit", "when", "review")
    }
    if (step > steps.lastIndex) step = steps.lastIndex
    val n = steps.size
    WizardScaffold("$appLabel · Lock setup", step, n, onClose, { step = it }, if (isEdit) "Save changes" else "Turn on lock", { onSave(r) }) { s ->
        when (steps[s]) {
            "style" -> WizardStep(s, n, "How should Ebb stop you?", "Pick the style that fits this app. You can mix styles across apps and change it any time.") {
                ChoiceCard(EbbIcons.Breather, "Breather", "Short forced break, then you're back in and the clock restarts. Good for apps you need but binge.", r.style == LockStyle.BREATHER) { r = r.copy(style = LockStyle.BREATHER, whenMode = if (r.whenMode == WhenMode.OVER_LIMIT) WhenMode.ALWAYS else r.whenMode) }
                ChoiceCard(EbbIcons.Pause, "Pause + one more minute", "Pauses at your limit. Buy a little extra time, but only as many times as you allow.", r.style == LockStyle.PAUSE) { r = r.copy(style = LockStyle.PAUSE, whenMode = if (r.whenMode == WhenMode.OVER_LIMIT) WhenMode.ALWAYS else r.whenMode) }
                ChoiceCard(EbbIcons.Square, "Hard lock", "Closed until your reset time. No buttons, no extensions.", r.style == LockStyle.HARD) { r = r.copy(style = LockStyle.HARD) }
            }
            "breather" -> WizardStep(s, n, "Tune the breather", "Every session gets a break once it hits the session length. You wait out the break, then the session clock resets.") {
                ListSlider("Session length", SESSION_VALUES, r.sessionMin, Fmt::minutes) { r = r.copy(sessionMin = it) }
                ListSlider("Break length", BREAK_VALUES, r.breakSec, Fmt::seconds, if (r.breakSkippable) "You can skip a break" else "Breaks you can't skip") { r = r.copy(breakSec = it) }
                SegCard("During the break show", listOf("Countdown", "Breathing", "Your usage"), r.breakVisual.ordinal, { r = r.copy(breakVisual = BreakVisual.entries[it]) })
                ToggleCard("Let me skip a break", "Off keeps breaks unskippable", r.breakSkippable) { r = r.copy(breakSkippable = it) }
            }
            "limit" -> WizardStep(s, n, "Set the limit", "When today's time in $appLabel reaches the limit, it pauses. Extra minutes are your safety valve.") {
                ListSlider("Daily limit", LIMIT_VALUES, r.limitMin, Fmt::minutes) { r = r.copy(limitMin = it) }
                ListSlider("Each extra is", (1..5).toList(), r.extraMin, { if (it == 1) "1 minute" else "$it minutes" }) { r = r.copy(extraMin = it) }
                ListSlider("Extras per day", (0..10).toList(), r.extraCap, { if (it == 0) "None" else "$it" }, "Resets at the start of your day") { r = r.copy(extraCap = it) }
            }
            "extras" -> WizardStep(s, n, "Make extras count", "Small hurdles make “one more minute” a real choice instead of a reflex.") {
                ToggleCard("Growing wait", "Wait 5 s before the first extra, then 10 s, 20 s…", r.escalatingWait) { r = r.copy(escalatingWait = it) }
                ToggleCard("Carry over unused extras", "Extras you don't use today roll into tomorrow", r.carryOver) { r = r.copy(carryOver = it) }
            }
            "exit" -> WizardStep(s, n, "Is there a way out?", "A hard lock is strongest with no exit. If you want a safety net, make it slow on purpose.") {
                SegCard("Emergency exit", listOf("None", "Type a phrase", "Long wait"), r.emergency.ordinal, { r = r.copy(emergency = Emergency.entries[it]) },
                    when (r.emergency) { Emergency.NONE -> "No way to open it early"; Emergency.PHRASE -> "Type “$EMERGENCY_PHRASE” to open for 15 min"; Emergency.WAIT -> "Wait it out on the lock screen to open for 15 min" })
                AnimatedVisibility(r.emergency == Emergency.WAIT) {
                    ListSlider("Wait length", WAIT_VALUES, r.emergencyWaitSec, Fmt::seconds) { r = r.copy(emergencyWaitSec = it) }
                }
                ToggleCard("Changes take effect tomorrow", "Stops you from loosening the lock in the moment", r.noEdit) { r = r.copy(noEdit = it) }
            }
            "when" -> WizardStep(s, n, "When does it apply?", "Choose when this lock is active. Outside these times $appLabel is tracked but never paused.") {
                val opts = if (r.style == LockStyle.PAUSE) listOf(WhenMode.ALWAYS, WhenMode.SCHEDULE) else WhenMode.entries
                val labels = opts.map { when (it) { WhenMode.ALWAYS -> "Always"; WhenMode.SCHEDULE -> "Schedule"; WhenMode.OVER_LIMIT -> "Over a limit" } }
                SegCard("Active", labels, opts.indexOf(r.whenMode).coerceAtLeast(0), { r = r.copy(whenMode = opts[it]) })
                AnimatedVisibility(r.whenMode == WhenMode.SCHEDULE) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DaysPicker(r.days) { r = r.copy(days = it) }
                        TimeCards(r.fromMin, r.untilMin, { r = r.copy(fromMin = it) }, { r = r.copy(untilMin = it) })
                    }
                }
                AnimatedVisibility(r.whenMode == WhenMode.OVER_LIMIT) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ListSlider("After this much a day", LIMIT_VALUES, r.limitMin, Fmt::minutes) { r = r.copy(limitMin = it) }
                        if (r.style == LockStyle.HARD) {
                            var pick by remember { mutableStateOf(false) }
                            EbbCard(Modifier.fillMaxWidth(), padding = 16.dp, onClick = { pick = true }) {
                                Text("Opens again at", style = T.small.copy(fontSize = 13.sp), color = Ebb.Muted)
                                Text(Fmt.clock(r.resetMinute), style = T.title.copy(fontSize = 22.sp, fontWeight = FontWeight(700)))
                            }
                            if (pick) TimeDialog(r.resetMinute, { pick = false }) { r = r.copy(resetMinute = it); pick = false }
                        }
                    }
                }
                if (r.style == LockStyle.BREATHER) ToggleCard("Ease in", "First week, breaks start at 10 sec and grow", r.easeIn) { r = r.copy(easeIn = it) }
            }
            "review" -> WizardStep(s, n, "Look right?", "Tap any line to jump back and change it.") {
                val idx = { id: String -> steps.indexOf(id) }
                val rows = buildList {
                    add(Triple("App", appLabel, 0))
                    add(Triple("Style", styleName(r.style).substringBefore(" +").let { if (r.style == LockStyle.PAUSE) "Pause + 1 more" else it }, 0))
                    when (r.style) {
                        LockStyle.BREATHER -> {
                            add(Triple("Session", Fmt.minutes(r.sessionMin), idx("breather")))
                            add(Triple("Break", "${Fmt.seconds(r.breakSec)}, ${r.breakVisual.name.lowercase().replace("usage", "your usage")}", idx("breather")))
                        }
                        LockStyle.PAUSE -> {
                            add(Triple("Daily limit", Fmt.minutes(r.limitMin), idx("limit")))
                            add(Triple("Extras", if (r.extraCap == 0) "None" else "${r.extraCap} × ${r.extraMin} min", idx("limit")))
                            add(Triple("Growing wait", if (r.escalatingWait) "On" else "Off", idx("extras")))
                            add(Triple("Carry over", if (r.carryOver) "On" else "Off", idx("extras")))
                        }
                        LockStyle.HARD -> {
                            add(Triple("Way out", when (r.emergency) { Emergency.NONE -> "None"; Emergency.PHRASE -> "Type a phrase"; Emergency.WAIT -> "Wait ${Fmt.seconds(r.emergencyWaitSec)}" }, idx("exit")))
                            add(Triple("Changes", if (r.noEdit) "Take effect tomorrow" else "Right away", idx("exit")))
                        }
                    }
                    add(Triple("Active", activeLabel(r), idx("when")))
                    if (r.style == LockStyle.BREATHER) add(Triple("Skip a break", if (r.breakSkippable) "Allowed" else "Never", idx("breather")))
                }
                ReviewCard(rows) { step = it }
                val est by produceState<String?>(null, r) { value = estimate(r) }
                EstimateCard(est)
                if (queuedNote != null) EstimateCard(queuedNote)
                if (onDelete != null) Text("Remove this lock", style = T.label, color = Color(0xFFFF8A8A),
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(10.dp))
            }
        }
    }
}

// ======================= TRACKING SETUP =======================
@Composable
fun TrackingWizard(
    s0: Settings,
    apps: List<InstalledApp>,
    topApps: List<InstalledApp>,
    ignored0: Set<String>,
    overrides0: Map<String, Category>,
    notifAccess: Boolean,
    onOpenNotifAccess: () -> Unit,
    onClose: () -> Unit,
    onSave: (Settings, Set<String>, Map<String, Category>) -> Unit,
) {
    var s by remember { mutableStateOf(s0) }
    var ignored by remember { mutableStateOf(ignored0) }
    var overrides by remember { mutableStateOf(overrides0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var catFor by remember { mutableStateOf<InstalledApp?>(null) }
    val n = 5
    WizardScaffold("Tracking setup", step, n, onClose, { step = it }, "Save", { onSave(s.copy(trackingConfigured = true), ignored, overrides) }) { i ->
        when (i) {
            0 -> WizardStep(i, n, "What counts?", "Decide what a pickup is and when your day rolls over.") {
                SegCard("A pickup is", listOf("Unlocking", "Screen turning on"), if (s.pickupMode == "UNLOCK") 0 else 1, { s = s.copy(pickupMode = if (it == 0) "UNLOCK" else "SCREEN_ON") },
                    if (s.pickupMode == "UNLOCK") "Glancing at the lock screen doesn't count" else "Every time the screen wakes up counts")
                ListSlider("My day starts at", (0..6).toList(), s.dayStartHour, { Fmt.clock(it * 60) }, "Late nights count toward the day before") { s = s.copy(dayStartHour = it) }
            }
            1 -> WizardStep(i, n, "Apps to leave out", "Ignored apps never count toward screen time, limits or insights.", scroll = false) {
                Text("${ignored.size} ignored", style = T.small, color = Ebb.Muted)
                AppChecklist(apps, ignored) { pkg -> ignored = if (pkg in ignored) ignored - pkg else ignored + pkg }
            }
            2 -> WizardStep(i, n, "Sort your apps", "Categories color your charts and decide what counts as school. Tap one to change it.", scroll = false) {
                TextFieldCard("Name your custom category", s.customCategoryName, { s = s.copy(customCategoryName = it.take(18)) }, "Custom")
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    items(topApps, key = { it.pkg }) { a ->
                        val c = overrides[a.pkg] ?: a.category
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { catFor = a }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(a.pkg, a.label, size = 32.dp, corner = 10.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(a.label, style = T.bodyStrong, modifier = Modifier.weight(1f))
                            Row(Modifier.clip(CircleShape).background(c.color().copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Dot(c.color()); Spacer(Modifier.width(6.dp))
                                Text(if (c == Category.CUSTOM) s.customCategoryName else c.label, style = T.small.copy(fontWeight = FontWeight(600)), color = c.color())
                            }
                        }
                    }
                }
            }
            3 -> WizardStep(i, n, "Notifications", "Counting notifications powers the “quick checks” insight and bundling.") {
                ToggleCard("Count notifications", "Only counts them. Ebb never reads or stores their text.", s.countNotifications) { s = s.copy(countNotifications = it) }
                EbbCard(Modifier.fillMaxWidth(), padding = 12.dp) { PermRow(Perm.NOTIFICATIONS, notifAccess) { onOpenNotifAccess() } }
            }
            else -> WizardStep(i, n, "Look right?", "Tap any line to jump back and change it.") {
                ReviewCard(listOf(
                    Triple("Pickups", if (s.pickupMode == "UNLOCK") "Unlocks" else "Screen on", 0),
                    Triple("Day starts", Fmt.clock(s.dayStartHour * 60), 0),
                    Triple("Ignored apps", if (ignored.isEmpty()) "None" else "${ignored.size}", 1),
                    Triple("Custom category", s.customCategoryName, 2),
                    Triple("Changed categories", "${overrides.size}", 2),
                    Triple("Count notifications", if (s.countNotifications) (if (notifAccess) "On" else "On · needs access") else "Off", 3),
                )) { step = it }
            }
        }
    }
    catFor?.let { a -> CategoryDialog(overrides[a.pkg] ?: a.category, s.customCategoryName, { catFor = null }) { c -> overrides = overrides + (a.pkg to c); catFor = null } }
}

@Composable
fun ColumnScope.AppChecklist(apps: List<InstalledApp>, checked: Set<String>, onToggle: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    TextFieldCard("Search", q, { q = it }, "App name")
    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
        items(apps.filter { q.isBlank() || it.label.contains(q, true) }, key = { it.pkg }) { a ->
            val on = a.pkg in checked
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onToggle(a.pkg) }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a.pkg, a.label, size = 32.dp, corner = 10.dp)
                Spacer(Modifier.width(12.dp))
                Text(a.label, style = T.bodyStrong, modifier = Modifier.weight(1f))
                CheckBox(on)
            }
        }
    }
}

@Composable
fun CheckBox(on: Boolean) {
    val bg by animateColorAsState(if (on) Ebb.Teal else Color.Transparent, label = "cbx")
    Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(bg).border(2.dp, if (on) Ebb.Teal else Color(0xFF3A4152), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
        AnimatedVisibility(on, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) { Icon(EbbIcons.Check, null, tint = Ebb.TealInk, modifier = Modifier.size(16.dp)) }
    }
}

// ======================= INSIGHT TUNING =======================
@Composable
fun InsightWizard(s0: Settings, onClose: () -> Unit, onSave: (Settings) -> Unit) {
    var s by remember { mutableStateOf(s0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val n = 4
    fun toggle(t: InsightType, on: Boolean) { s = s.copy(insightTypes = if (on) s.insightTypes + t else s.insightTypes - t) }
    WizardScaffold("Insight tuning", step, n, onClose, { step = it }, "Save", { onSave(s) }) { i ->
        when (i) {
            0 -> WizardStep(i, n, "Habits to watch", "Pick the patterns Ebb should point out. Each one comes with a one-tap fix.") {
                listOf(InsightType.LONG_SESSIONS, InsightType.LATE_NIGHT, InsightType.QUICK_CHECKS).forEach { t -> ToggleCard(t.label, t.blurb, t in s.insightTypes) { toggle(t, it) } }
            }
            1 -> WizardStep(i, n, "Changes and wins", "Spikes flag an app jumping up. Wins celebrate what's going well.") {
                listOf(InsightType.SPIKES, InsightType.WINS).forEach { t -> ToggleCard(t.label, t.blurb, t in s.insightTypes) { toggle(t, it) } }
                SegCard("How picky", Strictness.entries.map { it.label }, s.strictness.ordinal, { s = s.copy(strictness = Strictness.entries[it]) },
                    when (s.strictness) { Strictness.GENTLE -> "Only the big stuff"; Strictness.BALANCED -> "A sensible middle"; Strictness.STRICT -> "Speak up early" })
            }
            2 -> WizardStep(i, n, "How often", "Keep it to a few ideas at a time, and never during your quiet hours.") {
                SegCard("Suggestions at once", listOf("1", "3", "5"), listOf(1, 3, 5).indexOf(s.maxInsights).coerceAtLeast(0), { s = s.copy(maxInsights = listOf(1, 3, 5)[it]) })
                SegCard("Tell me about new ones", listOf("Never", "Daily", "Weekly"), listOf("OFF", "DAILY", "WEEKLY").indexOf(s.insightNotify).coerceAtLeast(0), { s = s.copy(insightNotify = listOf("OFF", "DAILY", "WEEKLY")[it]) })
                ToggleCard("Quiet hours", "No insight notifications in this window", s.quietEnabled) { s = s.copy(quietEnabled = it) }
                AnimatedVisibility(s.quietEnabled) { TimeCards(s.quietFrom, s.quietUntil, { s = s.copy(quietFrom = it) }, { s = s.copy(quietUntil = it) }) }
            }
            else -> WizardStep(i, n, "Look right?", "Tap any line to jump back and change it.") {
                ReviewCard(listOf(
                    Triple("Watching", InsightType.entries.filter { it in s.insightTypes && it.ordinal < 3 }.joinToString { it.label }.ifEmpty { "Nothing" }, 0),
                    Triple("Also", InsightType.entries.filter { it in s.insightTypes && it.ordinal >= 3 }.joinToString { it.label }.ifEmpty { "Nothing" }, 1),
                    Triple("How picky", s.strictness.label, 1),
                    Triple("At once", "${s.maxInsights}", 2),
                    Triple("Notify", s.insightNotify.lowercase().replaceFirstChar { it.uppercase() }.replace("Off", "Never"), 2),
                    Triple("Quiet hours", if (s.quietEnabled) "${Fmt.clock(s.quietFrom)}–${Fmt.clock(s.quietUntil)}" else "Off", 2),
                )) { step = it }
            }
        }
    }
}

// ======================= FOCUS PRESET =======================
@Composable
fun FocusWizard(p0: FocusPreset, apps: List<InstalledApp>, onClose: () -> Unit, onSave: (FocusPreset) -> Unit, onDelete: (() -> Unit)?) {
    var p by remember { mutableStateOf(p0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val n = 4
    fun set(csv: String) = csv.split(",").filter { it.isNotBlank() }.toSet()
    WizardScaffold("Focus preset", step, n, onClose, { step = it }, "Save preset", { onSave(p) }, nextEnabled = step != 0 || p.name.isNotBlank()) { i ->
        when (i) {
            0 -> WizardStep(i, n, "Name and length", "A preset is a focus session you can start in one tap.") {
                TextFieldCard("Name", p.name, { p = p.copy(name = it.take(32)) }, "Homework, Robotics code…")
                ListSlider("Length", (5..180 step 5).toList(), p.minutes, Fmt::minutes) { p = p.copy(minutes = it) }
            }
            1 -> WizardStep(i, n, if (p.mode == "SELECTED") "What gets paused" else "What stays open", "Pick apps to pause, or pause everything except a few you need.", scroll = false) {
                Segmented(listOf("Pause these", "All except these"), if (p.mode == "SELECTED") 0 else 1, { p = p.copy(mode = if (it == 0) "SELECTED" else "ALL_BUT") }, Modifier.fillMaxWidth())
                val chosen = if (p.mode == "SELECTED") set(p.pausedPkgs) else set(p.allowedPkgs)
                AppChecklist(apps, chosen) { pkg ->
                    val n2 = if (pkg in chosen) chosen - pkg else chosen + pkg
                    p = if (p.mode == "SELECTED") p.copy(pausedPkgs = n2.joinToString(",")) else p.copy(allowedPkgs = n2.joinToString(","))
                }
            }
            2 -> WizardStep(i, n, "How firm?", "Decide whether you can bail out early. Calls and Ebb always work.") {
                ChoiceCard(EbbIcons.Pause, "I can end early", "An End early button stays on the timer.", p.style == "SOFT") { p = p.copy(style = "SOFT") }
                ChoiceCard(EbbIcons.Lock, "Locked in", "No ending early. You can still add 5 minutes.", p.style == "HARD") { p = p.copy(style = "HARD") }
            }
            else -> WizardStep(i, n, "Look right?", "Tap any line to jump back and change it.") {
                ReviewCard(listOf(
                    Triple("Name", p.name, 0),
                    Triple("Length", Fmt.minutes(p.minutes), 0),
                    Triple(if (p.mode == "SELECTED") "Pauses" else "Keeps open", "${(if (p.mode == "SELECTED") set(p.pausedPkgs) else set(p.allowedPkgs)).size} apps", 1),
                    Triple("Ending early", if (p.style == "SOFT") "Allowed" else "Locked in", 2),
                )) { step = it }
                if (onDelete != null) Text("Delete preset", style = T.label, color = Color(0xFFFF8A8A), modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(10.dp))
            }
        }
    }
}

// ======================= SCHEDULE =======================
private val SCHEDULE_CATS = listOf(Category.VIDEO, Category.SOCIAL, Category.GAMES, Category.MUSIC, Category.OTHER, Category.CUSTOM)

@Composable
fun ScheduleWizard(s0: Schedule, customName: String, onClose: () -> Unit, onSave: (Schedule) -> Unit, onDelete: (() -> Unit)?) {
    var sc by remember { mutableStateOf(s0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val n = 3
    val cats = sc.categories.split(",").filter { it.isNotBlank() }.toSet()
    WizardScaffold("Schedule", step, n, onClose, { step = it }, "Save schedule", { onSave(sc) }, nextEnabled = sc.name.isNotBlank()) { i ->
        when (i) {
            0 -> WizardStep(i, n, "What to pause", "Apps in these categories are paused while the schedule is on. School apps never are.") {
                TextFieldCard("Name", sc.name, { sc = sc.copy(name = it.take(28)) }, "Wind down")
                EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                    Text("Categories", style = T.bodyStrong.copy(fontSize = 16.sp))
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SCHEDULE_CATS.forEach { c ->
                            val on = c.name in cats
                            val bg by animateColorAsState(if (on) c.color().copy(alpha = 0.22f) else Ebb.Ghost, label = "sc")
                            Row(Modifier.clip(CircleShape).background(bg).border(1.dp, if (on) c.color() else Color.Transparent, CircleShape)
                                .clickable { sc = sc.copy(categories = (if (on) cats - c.name else cats + c.name).joinToString(",")) }.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Dot(c.color()); Spacer(Modifier.width(7.dp))
                                Text(if (c == Category.CUSTOM) customName else c.label, style = T.label, color = if (on) Ebb.Text else Ebb.Sub)
                            }
                        }
                    }
                }
                SegCard("Icon", listOf("Moon", "Gear"), if (sc.icon == "moon") 0 else 1, { sc = sc.copy(icon = if (it == 0) "moon" else "gear") })
            }
            1 -> WizardStep(i, n, "When", "Pick the days and hours. Overnight times are fine, like 10:30 pm to 7:00 am.") {
                DaysPicker(sc.days) { sc = sc.copy(days = it) }
                TimeCards(sc.fromMin, sc.untilMin, { sc = sc.copy(fromMin = it) }, { sc = sc.copy(untilMin = it) })
            }
            else -> WizardStep(i, n, "Look right?", "Tap any line to jump back and change it.") {
                ReviewCard(listOf(
                    Triple("Name", sc.name, 0),
                    Triple("Pauses", cats.mapNotNull { n2 -> Category.entries.firstOrNull { it.name == n2 } }.joinToString { if (it == Category.CUSTOM) customName else it.label }.ifEmpty { "Nothing yet" }, 0),
                    Triple("Days", Days.label(sc.days), 1),
                    Triple("Time", "${Fmt.clock(sc.fromMin)} – ${Fmt.clock(sc.untilMin)}", 1),
                )) { step = it }
                if (onDelete != null) Text("Delete schedule", style = T.label, color = Color(0xFFFF8A8A), modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(10.dp))
            }
        }
    }
}
