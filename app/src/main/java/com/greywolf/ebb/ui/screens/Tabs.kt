package com.greywolf.ebb.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.core.*
import com.greywolf.ebb.ui.*
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*
import kotlin.math.abs

private val ScreenPad = Modifier.padding(horizontal = 18.dp)

@Composable
fun TabColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(ScreenPad).padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

fun insightTone(t: InsightType) = when (t) {
    InsightType.LATE_NIGHT -> Tone.Coral
    InsightType.QUICK_CHECKS -> Tone.Indigo
    InsightType.LONG_SESSIONS -> Tone.Indigo
    InsightType.SPIKES -> Tone.Amber
    InsightType.WINS -> Tone.Teal
}

// ======================= TODAY =======================
@Composable
fun TodayScreen(
    ui: TodayUi,
    suggestions: List<Insight>,
    initial: String,
    onApp: (String) -> Unit,
    onSeeAll: () -> Unit,
    onSuggestion: (Insight) -> Unit,
    onDismiss: (Insight) -> Unit,
    onProfile: () -> Unit,
    onUpdates: () -> Unit = {},
) {
    TabColumn {
        Column {
            ScreenHeader(ui.dateLabel, "Today") { Avatar(initial, onProfile) }
            // 1.1: Uplink's "Incoming transmission" card; zero height unless a new version is waiting
            UplinkCard(onUpdates)
        }
        // Ring card
        EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CategoryRing(ui.slices.map { it.category.color() to it.ms.toFloat() }, Modifier.size(224.dp), key = ui.totalMs > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Fmt.dur(animatedCount(ui.totalMs, ui.totalMs > 0)), style = T.big)
                        Text("screen time", style = T.small.copy(fontSize = 13.sp), color = Ebb.Sub)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                ui.slices.filter { it.category != Category.OTHER }.take(4).forEach {
                    Row(Modifier.padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(it.category.color()); Spacer(Modifier.width(5.dp)); Text(it.name, style = T.small, color = Ebb.GhostText)
                    }
                }
            }
            if (ui.avgMs > 0) {
                Spacer(Modifier.height(12.dp))
                val diff = ((ui.totalMs - ui.avgMs) / 60_000).toInt()
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (diff <= 0) Chip("${abs(diff)} min under your average", Tone.Teal, icon = EbbIcons.ArrowDown)
                    else Chip("$diff min over your average", Tone.Coral, icon = EbbIcons.ArrowUp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(animatedCount(ui.pickups.toLong(), ui.pickups).toString(), "Pickups", Modifier.weight(1f))
            StatTile(ui.firstPickup, "First pickup", Modifier.weight(1f))
            StatTile(if (ui.notificationsKnown) animatedCount(ui.notifications.toLong(), ui.notifications).toString() else "—", "Notifications", Modifier.weight(1f))
        }
        if (suggestions.isNotEmpty()) SuggestionPager(suggestions, onSuggestion, onDismiss)
        if (ui.topApps.isNotEmpty()) {
            SectionHeader("Top apps", "See all", onSeeAll)
            EbbCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                ui.topApps.take(5).distinctBy { it.pkg }.forEach { a ->
                    key(a.pkg) {
                        AppRow(a.pkg, a.label, Fmt.dur(a.todayMs), "${a.category.label} · ${a.opens} opens", onClick = { onApp(a.pkg) },
                            sharedKey = appSharedKey("today", a.pkg))
                    }
                }
            }
        } else if (!ui.loading) {
            EbbCard(Modifier.fillMaxWidth()) { EmptyNote("No app use yet today. Ebb will fill this in as you go.") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestionPager(items: List<Insight>, onAction: (Insight) -> Unit, onDismiss: (Insight) -> Unit) {
    var idx by remember(items) { mutableIntStateOf(0) }
    val cur = items.getOrNull(idx.coerceAtMost(items.lastIndex)) ?: return
    EbbCard(
        Modifier.fillMaxWidth(), padding = 18.dp,
        brush = Brush.linearGradient(listOf(Color(0xFF1A1F35), Color(0xFF141822)), Offset.Zero, Offset(900f, 600f)),
        borderColor = Color(0xFF262C45),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Chip("Suggestion", Tone.Indigo, icon = EbbIcons.Sparkle)
            Spacer(Modifier.weight(1f))
            Text("${idx + 1} of ${items.size}", style = T.small, color = Ebb.Muted)
        }
        AnimatedContent(cur, transitionSpec = {
            (slideInHorizontally(spring(0.8f, 400f)) { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally(spring(0.8f, 400f)) { -it / 3 } + fadeOut())
        }, label = "sugg") { s ->
            Column {
                Spacer(Modifier.height(12.dp))
                Text(s.title, style = T.title.copy(fontSize = 18.sp, lineHeight = 24.sp))
                Spacer(Modifier.height(14.dp))
                // FlowRow: at large text sizes the second button wraps instead of being cut ("Dismi").
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (s.actionLabel != null) PillButton(s.actionLabel, { onAction(s) }, fontSize = 14)
                    PillButton("Not now", { if (idx < items.lastIndex) idx++ else onDismiss(s) }, kind = BtnKind.Ghost, fontSize = 14)
                }
            }
        }
    }
}

// ======================= TRENDS =======================
@Composable
fun TrendsScreen(ui: TrendsUi, onPeriod: (Period) -> Unit) {
    TabColumn {
        ScreenHeader(ui.rangeLabel, "Trends")
        Segmented(Period.entries.map { it.label }, ui.period.ordinal, { onPeriod(Period.entries[it]) }, Modifier.fillMaxWidth(), height = 46.dp)
        EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(if (ui.period == Period.YEAR) "Monthly average per day" else "Daily average", style = T.small.copy(fontSize = 13.sp), color = Ebb.Sub)
                    Text(Fmt.dur(animatedCount(ui.avgMs, ui.period to ui.avgMs)), style = T.big.copy(fontSize = 34.sp), modifier = Modifier.padding(top = 2.dp))
                }
                ui.deltaPct?.let { d ->
                    val vs = when (ui.period) { Period.WEEK -> "last week"; Period.MONTH -> "last month"; Period.YEAR -> "last year" }
                    if (d >= 0) Chip("$d% vs $vs", Tone.Coral, icon = EbbIcons.ArrowUp, modifier = Modifier.padding(top = 18.dp))
                    else Chip("${-d}% vs $vs", Tone.Teal, icon = EbbIcons.ArrowDown, modifier = Modifier.padding(top = 18.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            val avgMin = if (ui.bars.isEmpty()) 0f else ui.bars.map { it.second }.filter { it > 0 }.let { l -> if (l.isEmpty()) 0f else l.average().toFloat() / 60_000f }
            BarChart(
                ui.bars.mapIndexed { i, (l, v) -> BarSpec(l, v / 60_000f, i == ui.highlightIndex) },
                Modifier.fillMaxWidth(), avg = avgMin, key = ui.period,
                barWidthFraction = if (ui.bars.size > 14) 0.55f else 0.62f,
            )
        }
        EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
            Text("By category", style = T.title.copy(fontSize = 15.sp))
            Spacer(Modifier.height(14.dp))
            val shown = ui.slices.filter { it.ms > 0 }
            StackedBar(shown.map { it.category.color() to it.ms.toFloat() }, key = ui.period)
            Spacer(Modifier.height(14.dp))
            val days = when (ui.period) { Period.WEEK -> 7; Period.MONTH -> 30; Period.YEAR -> 365 }
            shown.filter { it.category != Category.OTHER }.take(6).chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    row.forEach { s ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Dot(s.category.color(), 9.dp); Spacer(Modifier.width(7.dp))
                            Text(buildAnnotatedString {
                                append(s.name + " "); withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(Fmt.dur(s.ms)) }
                            }, style = T.body.copy(fontSize = 14.sp, fontWeight = FontWeight(550)))
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Text("Averages per day over this ${ui.period.label.lowercase()}.".takeIf { days > 0 } ?: "", style = T.tiny, color = Ebb.Muted, modifier = Modifier.padding(top = 6.dp))
        }
        EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("When you use it", style = T.title.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
                ui.peakLabel?.let { Chip("Peak $it", Tone.Teal) }
            }
            Spacer(Modifier.height(14.dp))
            Heatmap(ui.heat, key = ui.period)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("12a", "6a", "12p", "6p", "12a").forEachIndexed { i, l ->
                    Text(l, style = T.tiny, color = Ebb.Muted, modifier = Modifier.weight(1f), textAlign = if (i == 4) androidx.compose.ui.text.style.TextAlign.End else null)
                }
            }
        }
    }
}

// ======================= INSIGHTS =======================
@Composable
fun InsightsScreen(ui: InsightsUi, onAction: (Insight) -> Unit, onDismiss: (Insight) -> Unit, onTune: () -> Unit) {
    TabColumn {
        ScreenHeader("Based on the last 7 days", "Insights") {
            Text("Tune", style = T.label, color = Ebb.Teal, modifier = Modifier.clip(CircleShape).clickable(onClick = onTune).padding(8.dp))
        }
        EbbCard(
            Modifier.fillMaxWidth(), padding = 18.dp,
            brush = Brush.linearGradient(listOf(Color(0xFF123A31), Color(0xFF13201F)), Offset.Zero, Offset(900f, 300f)),
            borderColor = Color(0xFF1F4A40),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(ui.score.score / 100f, Ebb.Teal, Modifier.size(78.dp), stroke = 7.dp, track = Color(0xFF1A3A33), key = ui.score.score) {
                    Text(animatedCount(ui.score.score.toLong(), ui.score.score).toString(), style = T.title.copy(fontSize = 19.sp, fontWeight = FontWeight(700)))
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Balance score", style = T.title.copy(fontSize = 19.sp))
                    Text(ui.score.note, style = T.body.copy(fontSize = 14.sp), color = Color(0xFF8FE9CF), modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        if (ui.cards.isEmpty()) {
            EbbCard(Modifier.fillMaxWidth()) {
                EmptyNote(if (ui.hasData) "Nothing to suggest right now. Ebb looks at your week every day and speaks up when something stands out." else "Insights show up after Ebb has a few days of your usage.")
            }
        }
        ui.cards.forEach { c -> key(c.key) { InsightCard(c, onAction, onDismiss) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InsightCard(c: Insight, onAction: (Insight) -> Unit, onDismiss: (Insight) -> Unit) {
    var visible by remember { mutableStateOf(true) }
    var acted by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(visible) {
        if (!visible) { kotlinx.coroutines.delay(280); if (acted == true) onAction(c) else onDismiss(c) }
    }
    AnimatedVisibility(visible, exit = shrinkVertically(spring(0.9f, 500f)) + fadeOut() + scaleOut(targetScale = 0.96f)) {
        EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
            Chip(c.tag, insightTone(c.type))
            Spacer(Modifier.height(12.dp))
            Text(c.title, style = T.title.copy(fontSize = 18.sp, lineHeight = 24.sp))
            Spacer(Modifier.height(6.dp))
            Text(c.body, style = T.body.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Ebb.Muted)
            if (c.type != InsightType.WINS) {
                Spacer(Modifier.height(14.dp))
                // FlowRow: at large text sizes the second button wraps instead of being cut ("Dismi").
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (c.actionLabel != null) PillButton(c.actionLabel, { acted = true; visible = false }, fontSize = 14)
                    PillButton("Dismiss", { acted = false; visible = false }, kind = BtnKind.Ghost, fontSize = 14)
                }
            }
        }
    }
}

// ======================= LIMITS =======================
@Composable
fun LimitsScreen(
    ui: LimitsUi,
    onFocusMinutes: (Int) -> Unit,
    onCustomFocus: () -> Unit,
    onStartFocus: () -> Unit,
    onOpenFocus: () -> Unit,
    onFocusPresets: () -> Unit,
    onAddTimer: () -> Unit,
    onApp: (String) -> Unit,
    onEditRule: (Long) -> Unit,
    onToggleSchedule: (Long, Boolean) -> Unit,
    onEditSchedule: (Long) -> Unit,
    onAddSchedule: () -> Unit,
    onFixPermissions: () -> Unit,
) {
    TabColumn {
        ScreenHeader("Stay in charge", "Limits")
        if (!ui.locksCanShow) {
            EbbCard(Modifier.fillMaxWidth(), color = Color(0xFF2A2214), borderColor = Color(0xFF4A3A1C), onClick = onFixPermissions) {
                Text("Locks need one more permission", style = T.bodyStrong, color = Ebb.Amber)
                Text("Turn on “Display over other apps” so Ebb can show the pause screen. Tap to fix.", style = T.small, color = Ebb.GhostText, modifier = Modifier.padding(top = 3.dp))
            }
        }
        FocusCard(ui, onFocusMinutes, onCustomFocus, onStartFocus, onOpenFocus, onFocusPresets)
        SectionHeader("App timers", "+ Add", onAddTimer)
        if (ui.timers.isEmpty()) {
            EbbCard(Modifier.fillMaxWidth()) { Text("No timers yet. Add one, or set a daily limit from any app's page.", style = T.body, color = Ebb.Muted) }
        } else EbbCard(Modifier.fillMaxWidth(), padding = 10.dp) {
            val sharedTimerPkgs = HashSet<String>()
            ui.timers.forEach { t ->
                key(t.ruleId) {
                    val frac = (t.usedMs / 60_000f / t.limitMin.coerceAtLeast(1)).coerceIn(0f, 1f)
                    // Only the first row for an app container-transforms into App detail; shared keys must be unique on screen.
                    val shared = if (sharedTimerPkgs.add(t.pkg)) appSharedKey("timer", t.pkg) else null
                    AppRow(t.pkg, t.label, Fmt.dur(t.usedMs), timerSubtitle(t), onClick = { onApp(t.pkg) }, progress = frac,
                        progressColor = timerColor(frac), valueSuffix = Fmt.dur(t.limitMin * 60_000L), modifier = Modifier.padding(vertical = 2.dp).testTag("timer-${t.ruleId}"),
                        sharedKey = shared)
                }
            }
        }
        if (ui.otherLocks.isNotEmpty()) {
            SectionHeader("Locks")
            EbbCard(Modifier.fillMaxWidth(), padding = 10.dp) {
                ui.otherLocks.forEach { l ->
                    key(l.ruleId) {
                        // Lock rows open lock setup, not App detail, so they take no part in shared transitions (sharedKey = null).
                        AppRow(l.pkg, l.label, if (l.enabled) "On" else "Off", lockSubtitle(l), onClick = { onEditRule(l.ruleId) }, modifier = Modifier.testTag("lock-${l.ruleId}"), sharedKey = null)
                    }
                }
            }
        }
        SectionHeader("Schedules", "+ Add", onAddSchedule)
        if (ui.schedules.isEmpty()) {
            EbbCard(Modifier.fillMaxWidth()) { Text("Schedules pause groups of apps at set times, like Wind down at night.", style = T.body, color = Ebb.Muted) }
        }
        ui.schedules.forEach { s -> key(s.id) {
            EbbCard(Modifier.fillMaxWidth().testTag("schedule-${s.id}"), onClick = { onEditSchedule(s.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (s.icon == "moon") EbbIcons.Moon else EbbIcons.Gear, null, tint = Ebb.GhostText, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = T.bodyStrong.copy(fontSize = 16.sp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("${Days.label(s.days).takeIf { s.days != Days.ALL }?.let { "$it · " } ?: ""}${Fmt.clock(s.fromMin)} – ${Fmt.clock(s.untilMin)}", style = T.small.copy(fontSize = 13.sp), color = Ebb.Muted)
                    }
                    EbbToggle(s.enabled, { onToggleSchedule(s.id, it) })
                }
            }
        } }
    }
}

fun styleLabel(s: LockStyle) = when (s) { LockStyle.BREATHER -> "Breather"; LockStyle.PAUSE -> "Pause + one more minute"; LockStyle.HARD -> "Hard lock" }

private fun timerSubtitle(t: TimerUi) = (if (t.enabled) "" else "Off · ") + styleLabel(t.style)

private fun lockSubtitle(l: TimerUi) = styleLabel(l.style) + when (l.whenMode) {
    WhenMode.SCHEDULE -> " · " + (Days.label(l.days).takeIf { l.days != Days.ALL }?.let { "$it, " } ?: "") + "${Fmt.clock(l.fromMin)} – ${Fmt.clock(l.untilMin)}"
    else -> " · always"
}

private fun timerColor(frac: Float): Color = when {
    frac >= 0.9f -> Ebb.Coral
    frac >= 0.6f -> Ebb.Indigo
    else -> Ebb.Teal
}

@Composable
fun FocusCard(ui: LimitsUi, onMinutes: (Int) -> Unit, onCustom: () -> Unit, onStart: () -> Unit, onOpen: () -> Unit, onPresets: () -> Unit) {
    EbbCard(
        Modifier.fillMaxWidth(), padding = 20.dp,
        brush = Brush.linearGradient(listOf(Color(0xFF262D5C), Color(0xFF1B2040)), Offset.Zero, Offset(900f, 500f)),
        borderColor = Color(0xFF353D72),
        onClick = if (ui.focus.active) onOpen else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (ui.focus.active) "Focus is on" else (ui.preset?.name?.takeIf { it != "Focus session" } ?: "Focus session"), style = T.title.copy(fontSize = 20.sp))
                Text(
                    if (ui.focus.active) "Tap to see the timer" else if (ui.pausedCount > 0) "Pauses ${ui.pausedCount} distracting apps" else "Pick apps to pause",
                    style = T.body.copy(fontSize = 14.sp), color = Color(0xFFB8C0F0), modifier = Modifier.padding(top = 2.dp),
                )
            }
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onPresets), contentAlignment = Alignment.Center) {
                Icon(EbbIcons.Target, "Focus presets", tint = Color(0xFFE9ECF5), modifier = Modifier.size(30.dp))
            }
        }
        if (!ui.focus.active) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val opts = listOf(25, 45, 90)
                val custom = ui.focusMinutes !in opts
                opts.forEach { m -> FocusChip("${m}m", ui.focusMinutes == m, Modifier.weight(1f)) { onMinutes(m) } }
                FocusChip(if (custom) "${ui.focusMinutes}" else "•••", custom, Modifier.width(46.dp)) { onCustom() }
                PillButton("Start", onStart, kind = BtnKind.Light, height = 46.dp, fontSize = 15)
            }
        }
    }
}

@Composable
private fun FocusChip(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Ebb.IndigoLight else Color(0xFF2C3466), label = "fc")
    val fg by animateColorAsState(if (on) Color(0xFF151A3A) else Color(0xFFDDE1FF), label = "fcf")
    val sc by animateFloatAsState(if (on) 1.04f else 1f, Motion.bouncy(), label = "fcs")
    Box(
        modifier.height(46.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.button.copy(fontSize = 15.sp), color = fg) }
}

