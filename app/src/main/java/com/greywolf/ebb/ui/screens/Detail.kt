package com.greywolf.ebb.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.FocusState
import com.greywolf.ebb.ui.*
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TopBar(onBack: () -> Unit, title: String? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconCircleButton(EbbIcons.Back, onBack, desc = "Back")
        if (title != null) Text(title, style = T.title, modifier = Modifier.padding(start = 4.dp))
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

fun ruleSummary(r: LockRule): String {
    val style = when (r.style) {
        LockStyle.BREATHER -> "Breather · ${Fmt.seconds(r.breakSec)} break every ${Fmt.minutes(r.sessionMin)}"
        LockStyle.PAUSE -> "Pause at ${Fmt.minutes(r.limitMin)} · ${r.extraCap} extra"
        LockStyle.HARD -> "Hard lock"
    }
    val whenTxt = when (r.whenMode) {
        WhenMode.ALWAYS -> if (r.style == LockStyle.PAUSE) "" else " · always"
        WhenMode.SCHEDULE -> " · ${Days.label(r.days)} ${Fmt.clock(r.fromMin)}–${Fmt.clock(r.untilMin)}"
        WhenMode.OVER_LIMIT -> if (r.style == LockStyle.PAUSE) "" else " · over ${Fmt.minutes(r.limitMin)}"
    }
    return style + whenTxt
}

// ======================= APP DETAIL =======================
@Composable
fun AppDetailScreen(
    ui: AppDetailUi,
    onBack: () -> Unit,
    onLimit: (Boolean, Int) -> Unit,
    onNudge: (Boolean, Int) -> Unit,
    onBundle: (Boolean) -> Unit,
    onSetupLock: () -> Unit,
    onEditRule: (Long) -> Unit,
    onCategory: () -> Unit,
    onIgnore: () -> Unit,
    sharedKey: String? = null,
) {
    Column(Modifier.fillMaxSize().then(if (sharedKey != null) Modifier.sharedBounds("app-$sharedKey") else Modifier).background(Ebb.Bg)) {
        var menu by remember { mutableStateOf(false) }
        TopBar(onBack) {
            Box {
                IconCircleButton(EbbIcons.More, { menu = true }, tint = Ebb.Sub, desc = "More")
                DropdownMenu(menu, { menu = false }, containerColor = Ebb.Card) {
                    DropdownMenuItem({ Text("Change category", style = T.body) }, { menu = false; onCategory() })
                    DropdownMenuItem({ Text("Don't track this app", style = T.body) }, { menu = false; onIgnore() })
                }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(ui.pkg, ui.label, size = 60.dp, corner = 18.dp, modifier = if (sharedKey != null) Modifier.sharedElement("icon-$sharedKey") else Modifier)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(ui.label, style = T.h1)
                    Text("${ui.category.label} · Opened ${ui.opensToday} times today", style = T.body.copy(fontSize = 13.5.sp), color = Ebb.Sub)
                }
            }
            EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("Today", style = T.small.copy(fontSize = 13.sp), color = Ebb.Sub)
                        Text(Fmt.dur(animatedCount(ui.todayMs, ui.pkg)), style = T.big.copy(fontSize = 36.sp))
                    }
                    if (ui.vsAvgMin != 0) {
                        if (ui.vsAvgMin > 0) Chip("${ui.vsAvgMin} min", Tone.Coral, icon = EbbIcons.ArrowUp, modifier = Modifier.padding(top = 18.dp))
                        else Chip("${abs(ui.vsAvgMin)} min", Tone.Teal, icon = EbbIcons.ArrowDown, modifier = Modifier.padding(top = 18.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                val c = ui.category.color()
                BarChart(
                    ui.week.mapIndexed { i, (l, v) -> BarSpec(l, v / 60_000f, i == ui.week.lastIndex) }, Modifier.fillMaxWidth(),
                    base = Color(0xFF3A2C2C).takeIf { ui.category == Category.VIDEO } ?: c.copy(alpha = 0.22f),
                    highlight = Brush.verticalGradient(listOf(c, c.copy(alpha = 0.85f))), key = ui.pkg, chartHeight = 120.dp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Fmt.dur(ui.avgSessionMs), "Avg session", Modifier.weight(1f))
                StatTile(Fmt.durPadded(ui.longestMs), "Longest", Modifier.weight(1f))
                StatTile(ui.notifications.toString(), "Notifications", Modifier.weight(1f))
            }
            SectionHeader("Controls")
            EbbCard(Modifier.fillMaxWidth()) {
                ToggleRow("Daily limit", "Pauses the app when time's up", ui.dailyLimitOn, { onLimit(it, ui.dailyLimitMin) })
                Spacer(Modifier.height(12.dp))
                // 15m .. 3h in 5-minute steps
                val f = (ui.dailyLimitMin - 15) / 165f
                var local by remember(ui.dailyLimitMin) { mutableFloatStateOf(f) }
                EbbSlider(local, { local = it; onLimit(true, 15 + (it * 165).roundToInt()) }, steps = 33)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("15m", style = T.small, color = Ebb.Muted)
                    Text(Fmt.durPadded((15 + (local * 165).roundToInt()) * 60_000L), style = T.small.copy(fontWeight = FontWeight(700)), color = Ebb.Text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    Text("3h", style = T.small, color = Ebb.Muted)
                }
            }
            EbbCard(Modifier.fillMaxWidth()) {
                ToggleRow("Session nudge", "Gentle reminder after ${ui.nudgeMin} min", ui.nudgeOn, { onNudge(it, ui.nudgeMin) })
                AnimatedVisibility(ui.nudgeOn, enter = expandVertically(spring(0.8f, 400f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(Modifier.padding(top = 12.dp)) {
                        var local by remember(ui.nudgeMin) { mutableFloatStateOf((ui.nudgeMin - 5) / 55f) }
                        EbbSlider(local, { local = it; onNudge(true, 5 + (it * 55).roundToInt()) }, steps = 11)
                    }
                }
            }
            EbbCard(Modifier.fillMaxWidth()) {
                ToggleRow("Bundle notifications", "Holds them and delivers once an hour", ui.bundled, onBundle)
            }
            SectionHeader("Locks")
            ui.rules.filter { it.origin != "daily_limit" }.forEach { r ->
                EbbCard(Modifier.fillMaxWidth(), onClick = { onEditRule(r.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(when (r.style) { LockStyle.BREATHER -> EbbIcons.Breather; LockStyle.PAUSE -> EbbIcons.Pause; LockStyle.HARD -> EbbIcons.Lock }, null, tint = Ebb.Teal, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(when (r.style) { LockStyle.BREATHER -> "Breather"; LockStyle.PAUSE -> "Pause + one more minute"; LockStyle.HARD -> "Hard lock" }, style = T.bodyStrong)
                            Text(ruleSummary(r), style = T.small, color = Ebb.Muted)
                        }
                        Icon(EbbIcons.Chevron, null, tint = Ebb.Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
            PillButton("Set up lock", onSetupLock, Modifier.fillMaxWidth(), height = 50.dp, fontSize = 15, leading = EbbIcons.Lock)
        }
    }
}

// ======================= ALL APPS =======================
@Composable
fun AllAppsScreen(title: String, apps: List<AppUsageUi>, onBack: () -> Unit, sharedOrigin: String? = null, onApp: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(Ebb.Bg)) {
        TopBar(onBack, title)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(apps, key = { it.pkg }) { a ->
                AppRow(a.pkg, a.label, if (a.todayMs > 0) Fmt.dur(a.todayMs) else "", "${a.category.label}${if (a.opens > 0) " · ${a.opens} opens" else ""}", onClick = { onApp(a.pkg) }, sharedKey = sharedOrigin?.let { appSharedKey(it, a.pkg) })
            }
            if (apps.isEmpty()) item { EmptyNote("No apps yet.") }
        }
    }
}

// ======================= FOCUS SESSION =======================
@Composable
fun FocusSessionScreen(state: FocusState, paused: List<FocusAppUi>, now: Long, onExtend: () -> Unit, onEnd: () -> Unit, onClose: () -> Unit) {
    val left = (state.endsAt - now).coerceAtLeast(0)
    val total = state.totalMs.coerceAtLeast(1)
    val frac by animateFloatAsState(left.toFloat() / total, Motion.spring(Spring.StiffnessLow, 1f), label = "focus")
    Box(
        Modifier.fillMaxSize().background(Ebb.Bg)
            .drawBehind { drawRect(Brush.radialGradient(listOf(Color(0xFF1E2550), Color(0x00000000)), Offset(size.width / 2, size.height * 0.42f), size.width * 0.95f)) }
    ) {
        IconCircleButton(EbbIcons.Close, onClose, Modifier.padding(12.dp).align(Alignment.TopStart), tint = Ebb.Sub, desc = "Hide")
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Row(
                Modifier.clip(CircleShape).background(Ebb.Indigo.copy(alpha = 0.16f)).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pulse = rememberInfiniteTransition(label = "pulse")
                val a by pulse.animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pa")
                Dot(Ebb.Indigo.copy(alpha = if (LocalReduceMotion.current) 1f else a), 9.dp); Spacer(Modifier.width(7.dp))
                Text("Focus on", style = T.label.copy(fontSize = 14.sp), color = Ebb.IndigoLight)
            }
            Spacer(Modifier.height(40.dp))
            ProgressRing(frac, Ebb.IndigoLight, Modifier.size(280.dp), stroke = 8.dp, track = Color(0xFF1E2236), animateIn = false) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Fmt.countdown(left), style = T.huge.copy(fontSize = 64.sp, fontWeight = FontWeight(300), letterSpacing = (-2).sp))
                    Text("of ${Fmt.countdown(total)}", style = T.body, color = Ebb.Sub)
                }
            }
            Spacer(Modifier.height(36.dp))
            Text(state.label, style = T.title.copy(fontSize = 20.sp), textAlign = TextAlign.Center)
            Text("${paused.size} apps paused · Calls still ring", style = T.body, color = Ebb.Sub, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                paused.take(5).forEach { AppIcon(it.pkg, it.label, size = 50.dp, corner = 14.dp, grayscale = true) }
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PillButton("+5 min", onExtend, kind = BtnKind.Ghost, height = 52.dp, fontSize = 16)
                if (state.canEnd) PillButton("End early", onEnd, kind = BtnKind.Light, height = 52.dp, fontSize = 16)
                else Text("Locked in until the timer ends", style = T.small, color = Ebb.Muted, modifier = Modifier.align(Alignment.CenterVertically))
            }
        }
    }
}
