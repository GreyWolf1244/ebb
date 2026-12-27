package com.greywolf.ebb.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.core.*
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

const val EMERGENCY_PHRASE = "I really need this right now"

/**
 * Shared lock-screen chrome. The message area scrolls (centered while it fits) and [actions] stay pinned at the bottom,
 * so buttons can never be pushed off a short screen or by a bigger display size / font. (1.1.2 and earlier centered one
 * non-scrolling column: on Daniel's OnePlus 6T the Breather's "Skip this break" link, its last child, fell off-screen.)
 * [content] gets the message area's height so a big visual can shrink to fit.
 */
@Composable
private fun LockFrame(glow: Color, actions: @Composable ColumnScope.() -> Unit = {}, content: @Composable ColumnScope.(areaHeight: Dp) -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Ebb.Bg)
            .drawBehind { drawRect(Brush.radialGradient(listOf(glow.copy(alpha = 0.32f), Color.Transparent), Offset(size.width / 2, size.height * 0.45f), size.width * 0.95f)) }
            .systemBarsPadding()
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val area = maxHeight
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = area).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) { content(area) }
            }
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, content = actions)
        }
    }
}

@Composable
private fun AppTag(pkg: String, label: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg, label, size = 30.dp, corner = 9.dp)
        Spacer(Modifier.width(10.dp))
        Text(text, style = T.body.copy(fontSize = 14.sp), color = Ebb.Sub)
    }
}

@Composable
fun BreatherLock(pkg: String, label: String, d: Decision.Break, now: Long, usageTodayMs: Long, onHome: () -> Unit, onSkip: () -> Unit) {
    val leftMs = (d.endsAt - now).coerceAtLeast(0)
    val frac = 1f - leftMs / (d.totalSec * 1000f).coerceAtLeast(1f)
    LockFrame(Ebb.Teal, actions = {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Ebb.Track)) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0.001f, 1f)).fillMaxHeight().clip(CircleShape).background(Ebb.Teal))
        }
        Spacer(Modifier.height(18.dp))
        PillButton("Go home", onHome, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, height = 52.dp, fontSize = 15)
        if (d.skippable) {
            Spacer(Modifier.height(10.dp))
            PillButton("Skip this break", onSkip, Modifier.fillMaxWidth(), kind = BtnKind.Outline, height = 52.dp, fontSize = 15)
        }
    }) { area ->
        // 270dp on a tall screen; shrinks on short screens or a big display size so the words keep their room.
        val visual = (area * 0.45f).coerceIn(140.dp, 270.dp)
        val small = visual < 220.dp
        AppTag(pkg, label, "Breather · session ${d.sessionNo}")
        Spacer(Modifier.height(if (small) 16.dp else 24.dp))
        Box(Modifier.size(visual), contentAlignment = Alignment.Center) {
            when (d.visual) {
                BreakVisual.BREATHING -> BreathingCircle(leftMs, small)
                BreakVisual.COUNTDOWN -> ProgressRing(1f - frac, Ebb.Teal, Modifier.fillMaxSize(), stroke = 8.dp, animateIn = false) {
                    Text(Fmt.countdown(leftMs), style = T.huge.copy(fontSize = if (small) 44.sp else 60.sp, fontWeight = FontWeight(300)))
                }
                BreakVisual.USAGE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Today on $label", style = T.body, color = Ebb.Sub, textAlign = TextAlign.Center)
                    Text(Fmt.dur(usageTodayMs), style = T.huge.copy(fontSize = if (small) 40.sp else 52.sp, fontWeight = FontWeight(600)))
                    Text("${d.sessionNo} ${if (d.sessionNo == 1) "break" else "breaks"} so far · ${Fmt.countdown(leftMs)} left", style = T.small, color = Ebb.Muted, textAlign = TextAlign.Center)
                }
            }
        }
        Spacer(Modifier.height(if (small) 16.dp else 24.dp))
        Text("${d.sessionMin} minutes in. Quick break.", style = T.title.copy(fontSize = 21.sp), textAlign = TextAlign.Center)
        Text(
            if (d.skippable) "$label opens again when the timer's done, or skip it if you need to. Your session clock resets."
            else "$label opens again when the timer's done. Your session clock resets.",
            style = T.body.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Ebb.Sub, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun BreathingCircle(leftMs: Long, small: Boolean = false) {
    val reduce = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "breath")
    val s by t.animateFloat(0.72f, 1f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bs")
    val scale = if (reduce) 0.9f else s
    val growing = derivedIn(s)
    val breathingIn = reduce || growing
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF2E8C76), Color(0xFF15372F), Color(0xFF0F1A1A))))
                .border(1.5.dp, Ebb.Teal.copy(alpha = 0.35f), CircleShape)
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (breathingIn) "Breathe in" else "Breathe out", style = T.title.copy(fontSize = if (small) 21.sp else 26.sp, fontWeight = FontWeight(600)))
            Text("${Fmt.countdown(leftMs)} left", style = T.body.copy(fontSize = 14.sp), color = Color(0xFF8FB8AE), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Tracks the direction of the breathing animation. */
@Composable
private fun derivedIn(s: Float): Boolean {
    var last by remember { mutableFloatStateOf(s) }
    var growing by remember { mutableStateOf(true) }
    if (s != last) { growing = s > last; last = s }
    return growing
}

@Composable
fun PauseLock(pkg: String, label: String, d: Decision.Paused, now: Long, resetLabel: String, onExtra: () -> Unit, onClose: () -> Unit) {
    LockFrame(Color(0xFFB8742C), actions = {
        if (d.extrasCap > 0) {
            val waiting = d.waitEndsAt > now
            val text = when {
                waiting -> "Hang on… ${Fmt.countdown(d.waitEndsAt - now)}"
                d.extrasLeft > 0 -> "One more minute${if (d.extraMin > 1) "s (${d.extraMin})" else ""} · ${d.extrasLeft} left"
                else -> "No extra minutes left today"
            }
            PillButton(text, onExtra, Modifier.fillMaxWidth(), kind = BtnKind.Amber, height = 56.dp, fontSize = 16, enabled = d.extrasLeft > 0 && !waiting)
            Spacer(Modifier.height(12.dp))
        }
        PillButton("Close $label", onClose, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, height = 56.dp, fontSize = 16)
    }) { _ ->
        AppTag(pkg, label, "Daily limit reached")
        Spacer(Modifier.height(30.dp))
        Icon(EbbIcons.Pause, null, tint = Ebb.Amber, modifier = Modifier.size(76.dp))
        Spacer(Modifier.height(26.dp))
        Text("$label is paused", style = T.h1.copy(fontSize = 25.sp), textAlign = TextAlign.Center)
        Text("You've used your ${Fmt.minutes(d.limitMin).replace("1h", "1 hour")} today. It's back at $resetLabel.", style = T.body.copy(fontSize = 15.sp, lineHeight = 22.sp),
            color = Ebb.Sub, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        if (d.extrasCap > 0) {
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(Ebb.Card).border(1.dp, Ebb.Border, CircleShape).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Extra minutes left today", style = T.body.copy(fontSize = 14.sp), color = Ebb.Sub, modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(d.extrasCap.coerceAtMost(10)) { i -> Dot(if (i < d.extrasLeft) Ebb.Amber else Ebb.ToggleOff, 10.dp) }
                }
            }
        }
    }
}

@Composable
fun HardLock(pkg: String, label: String, d: Decision.Locked, now: Long, onHome: () -> Unit, onEmergency: () -> Unit, scheduleName: String? = null) {
    var phraseMode by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var waitStarted by remember { mutableLongStateOf(0L) }
    LockFrame(Color(0xFFB0306A), actions = {
        PillButton("Go home", onHome, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, height = 56.dp, fontSize = 16)
        when (d.emergency) {
            Emergency.PHRASE -> if (!phraseMode) PillButton("Emergency exit", { phraseMode = true }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = BtnKind.Outline, height = 48.dp, fontSize = 14)
            Emergency.WAIT -> {
                val left = if (waitStarted == 0L) d.emergencyWaitSec * 1000L else (waitStarted + d.emergencyWaitSec * 1000L - now)
                LaunchedEffect(left <= 0 && waitStarted > 0) { if (left <= 0 && waitStarted > 0) onEmergency() }
                PillButton(if (waitStarted == 0L) "Emergency exit: wait ${Fmt.seconds(d.emergencyWaitSec)}" else "Opening in ${Fmt.countdown(left)}… stay here",
                    { if (waitStarted == 0L) waitStarted = now }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = BtnKind.Outline, height = 48.dp, fontSize = 14)
            }
            Emergency.NONE -> {}
        }
    }) { _ ->
        AppTag(pkg, label, scheduleName ?: "Hard lock")
        Spacer(Modifier.height(26.dp))
        Box(Modifier.size(84.dp).clip(RoundedCornerShape(26.dp)).border(1.5.dp, Color(0xFF3A2A40), RoundedCornerShape(26.dp)).background(Color(0xFF1A1420)), contentAlignment = Alignment.Center) {
            Icon(EbbIcons.Lock, null, tint = Color(0xFFD6407D), modifier = Modifier.size(42.dp))
        }
        Spacer(Modifier.height(26.dp))
        Text("$label is locked", style = T.h1.copy(fontSize = 26.sp), textAlign = TextAlign.Center)
        if (d.opensAt != null) {
            Text("Opens again at", style = T.body.copy(fontSize = 15.sp), color = Ebb.Sub, modifier = Modifier.padding(top = 8.dp))
            val fmt = DateTimeFormatter.ofPattern("h:mm a")
            Text(Instant.ofEpochMilli(d.opensAt).atZone(ZoneId.systemDefault()).format(fmt).lowercase(), style = T.huge.copy(fontSize = 52.sp, fontWeight = FontWeight(300), letterSpacing = (-1.5).sp))
        } else Text("Until you turn this lock off.", style = T.body.copy(fontSize = 15.sp), color = Ebb.Sub, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(22.dp))
        val setOn = if (d.setAt > 0) DateTimeFormatter.ofPattern("MMM d").format(Instant.ofEpochMilli(d.setAt).atZone(ZoneId.systemDefault())) else "earlier"
        val note = when (d.emergency) {
            Emergency.NONE -> "You set this lock on $setOn with no way out."
            Emergency.PHRASE -> "You set this lock on $setOn. In an emergency you can type a phrase to open it for 15 minutes."
            Emergency.WAIT -> "You set this lock on $setOn. In an emergency you can wait ${Fmt.seconds(d.emergencyWaitSec)} to open it for 15 minutes."
        } + if (d.noEdit) " Changes to it take effect tomorrow." else ""
        Text(note, style = T.body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = Ebb.Sub,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ebb.Card).border(1.dp, Ebb.Border, RoundedCornerShape(22.dp)).padding(18.dp))
        AnimatedVisibility(phraseMode) {
            Column(Modifier.padding(top = 20.dp)) {
                Text("Type: $EMERGENCY_PHRASE", style = T.small, color = Ebb.Muted)
                Spacer(Modifier.height(8.dp))
                BasicTextField(typed, { typed = it }, singleLine = true, textStyle = T.body.copy(color = Ebb.Text), cursorBrush = SolidColor(Ebb.Teal),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ebb.Ghost).padding(14.dp))
                Spacer(Modifier.height(10.dp))
                PillButton("Open for 15 min", onEmergency, Modifier.fillMaxWidth(), kind = BtnKind.Danger, enabled = typed.trim().equals(EMERGENCY_PHRASE, ignoreCase = true))
            }
        }
    }
}

@Composable
fun FocusLock(pkg: String, label: String, d: Decision.Focus, now: Long, onHome: () -> Unit, onOpenFocus: () -> Unit) {
    LockFrame(Ebb.Indigo, actions = {
        PillButton("Back to focus", onHome, Modifier.fillMaxWidth(), kind = BtnKind.Indigo, height = 56.dp, fontSize = 16)
        Spacer(Modifier.height(12.dp))
        PillButton("Open timer", onOpenFocus, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, height = 56.dp, fontSize = 16)
    }) { _ ->
        AppTag(pkg, label, "Paused for focus")
        Spacer(Modifier.height(30.dp))
        Text(Fmt.countdown(d.endsAt - now), style = T.huge.copy(fontSize = 64.sp, fontWeight = FontWeight(300)))
        Text("left in ${d.label}", style = T.body.copy(fontSize = 15.sp), color = Ebb.Sub)
    }
}
