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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.greywolf.ebb.BuildConfig
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.Settings
import com.greywolf.ebb.ui.*
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*
import kotlin.math.roundToInt

enum class Perm(val title: String, val why: String, val icon: ImageVector, val required: Boolean) {
    USAGE("Usage access", "Lets Ebb read how long you use each app. Required.", EbbIcons.Trends, true),
    NOTIFICATIONS("Notification access", "Counts notifications and can bundle noisy apps. Optional.", EbbIcons.Bell, false),
    OVERLAY("Display over other apps", "Lets the pause screen appear when a lock kicks in.", EbbIcons.Layers, false),
    ACCESSIBILITY("Accessibility (faster locks)", "Spots app switches instantly for snappier locks. Optional.", EbbIcons.Hand, false),
}

fun PermState.has(p: Perm) = when (p) {
    Perm.USAGE -> usage; Perm.NOTIFICATIONS -> notifications; Perm.OVERLAY -> overlay; Perm.ACCESSIBILITY -> accessibility
}

@Composable
fun PermRow(p: Perm, granted: Boolean, onOpen: (Perm) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Ebb.Ghost), contentAlignment = Alignment.Center) {
            Icon(p.icon, null, tint = if (granted) Ebb.Teal else Ebb.GhostText, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = T.bodyStrong.copy(fontSize = 15.sp))
            Text(p.why, style = T.small, color = Ebb.Muted, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(10.dp))
        AnimatedContent(granted, transitionSpec = { (scaleIn(spring(0.6f, 500f)) + fadeIn()) togetherWith fadeOut() }, label = "perm") { g ->
            if (g) Box(Modifier.size(34.dp).clip(CircleShape).background(Ebb.Teal.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(EbbIcons.Check, "Granted", tint = Ebb.Teal, modifier = Modifier.size(18.dp))
            } else PillButton(if (p.required) "Allow" else "Turn on", { onOpen(p) }, kind = if (p.required) BtnKind.Primary else BtnKind.Ghost, height = 36.dp)
        }
    }
}

// ======================= SETTINGS =======================
@Composable
fun SettingsScreen(
    s: Settings,
    perms: PermState,
    onBack: () -> Unit,
    onTracking: () -> Unit,
    onInsights: () -> Unit,
    onFocusPresets: () -> Unit,
    onPerm: (Perm) -> Unit,
    onEnforcement: (Boolean) -> Unit,
    onNudges: (Boolean) -> Unit,
    onCountNotifications: (Boolean) -> Unit,
    onName: (String) -> Unit = {},
    onUpdates: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().background(Ebb.Bg)) {
        TopBar(onBack, "Settings")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextFieldCard("Your name (for the avatar)", s.displayName, { onName(it.take(24)) }, "Optional")
            SectionHeader("Set up, step by step")
            EbbCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                NavRow("Tracking", "Pickups by ${if (s.pickupMode == "UNLOCK") "unlock" else "screen on"} · Day starts ${Fmt.clock(s.dayStartHour * 60)}", EbbIcons.Today, onTracking)
                NavRow("Insights", "${s.insightTypes.size} kinds · up to ${s.maxInsights} at once · ${s.strictness.label}", EbbIcons.Insights, onInsights)
                NavRow("Focus presets", "Apps to pause, length, lock style", EbbIcons.Target, onFocusPresets)
            }
            SectionHeader("Quick switches")
            EbbCard(Modifier.fillMaxWidth()) {
                ToggleRow("Locks & timers", "Turn off to pause every lock at once", s.enforcementOn, onEnforcement)
                Spacer(Modifier.height(16.dp))
                ToggleRow("Session nudges", "Reminders you set on app pages", s.nudgesOn, onNudges)
                Spacer(Modifier.height(16.dp))
                ToggleRow("Count notifications", "Needs notification access", s.countNotifications, onCountNotifications)
            }
            SectionHeader("Permissions")
            EbbCard(Modifier.fillMaxWidth(), padding = 12.dp) { Perm.entries.forEach { PermRow(it, perms.has(it), onPerm) } }
            SectionHeader("Updates")
            EbbCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                NavRow("Updates (${com.greywolf.supplydrop.SupplyDropText.NAME})", dropSummary(rememberDropState()), EbbIcons.Drop, onUpdates)
            }
            SectionHeader("About")
            EbbCard(Modifier.fillMaxWidth()) {
                Text("Ebb ${BuildConfig.VERSION_NAME}", style = T.bodyStrong)
                Text("Your usage data stays on this phone. No account, no ads. Ebb only goes online to check for updates.", style = T.small, color = Ebb.Muted, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
fun NavRow(title: String, sub: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Ebb.Teal, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.bodyStrong.copy(fontSize = 15.sp))
            Text(sub, style = T.small, color = Ebb.Muted, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(EbbIcons.Chevron, null, tint = Ebb.Muted, modifier = Modifier.size(18.dp))
    }
}

// ======================= ONBOARDING =======================
private data class Intro(val title: String, val body: String)
private val intros = listOf(
    Intro("See where your time goes", "Ebb shows your screen time, pickups and patterns. Clear numbers, no guilt."),
    Intro("Locks that fit each app", "Take a breather, buy one more minute, or lock it till morning. You choose per app."),
    Intro("Private by design", "Your usage stays on this phone. No account, nothing uploaded. Ebb only connects to check for updates."),
)

@Composable
fun OnboardingScreen(perms: PermState, onPerm: (Perm) -> Unit, onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Ebb.Bg).background(Brush.radialGradient(listOf(Color(0xFF14303A), Color.Transparent), Offset(200f, 0f), 1400f)).systemBarsPadding().padding(24.dp)) {
        AnimatedContent(page, Modifier.weight(1f), transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally(spring(0.82f, 380f)) { it * dir } + fadeIn()) togetherWith (slideOutHorizontally(spring(0.82f, 380f)) { -it * dir } + fadeOut())
        }, label = "onb") { p ->
            if (p < 3) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                WaveMark(Modifier.size(96.dp), phase = p)
                Spacer(Modifier.height(36.dp))
                Text(intros[p].title, style = T.h1.copy(fontSize = 32.sp, lineHeight = 38.sp))
                Spacer(Modifier.height(12.dp))
                Text(intros[p].body, style = T.body.copy(fontSize = 16.sp, lineHeight = 24.sp), color = Ebb.Sub)
            } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                Text("A few permissions", style = T.h1.copy(fontSize = 30.sp))
                Spacer(Modifier.height(8.dp))
                Text("Only usage access is needed. Turn the rest on now or later in Settings.", style = T.body.copy(fontSize = 15.sp), color = Ebb.Sub)
                Spacer(Modifier.height(20.dp))
                EbbCard(Modifier.fillMaxWidth(), padding = 12.dp) { Perm.entries.forEach { PermRow(it, perms.has(it), onPerm) } }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    val w by animateDpAsState(if (i == page) 22.dp else 7.dp, Motion.bouncy(), label = "dot")
                    Box(Modifier.height(7.dp).width(w).clip(CircleShape).background(if (i == page) Ebb.Teal else Ebb.ToggleOff))
                }
            }
            Spacer(Modifier.weight(1f))
            if (page > 0) PillButton("Back", { page-- }, kind = BtnKind.Ghost, height = 50.dp)
            Spacer(Modifier.width(10.dp))
            if (page < 3) PillButton("Next", { page++ }, height = 50.dp, modifier = Modifier.width(120.dp))
            else PillButton(if (perms.usage) "Start" else "Later", onDone, height = 50.dp, modifier = Modifier.width(120.dp), kind = if (perms.usage) BtnKind.Primary else BtnKind.Ghost)
        }
    }
}

/** The Ebb wave mark, gently moving (still with reduce motion). */
@Composable
fun WaveMark(modifier: Modifier, phase: Int = 0) {
    val reduce = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "wave")
    val shift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "ws")
    androidx.compose.foundation.Canvas(modifier.clip(RoundedCornerShape(28.dp)).background(Color(0xFF111522))) {
        val w = size.width; val h = size.height
        for (k in 0..2) {
            val path = androidx.compose.ui.graphics.Path()
            val y0 = h * (0.38f + k * 0.14f)
            val amp = h * 0.07f
            val off = if (reduce) 0f else (shift + k * 0.2f + phase * 0.3f) * (2 * Math.PI).toFloat()
            path.moveTo(w * 0.16f, y0)
            var x = w * 0.16f
            while (x <= w * 0.84f) {
                val y = y0 + amp * kotlin.math.sin((x / w) * 2.2f * Math.PI.toFloat() * 2 + off)
                path.lineTo(x, y); x += 2f
            }
            drawPath(path, Ebb.Teal.copy(alpha = 1f - k * 0.3f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.065f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}

// ======================= DIALOGS =======================
@Composable
fun EbbDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ebb.Card).border(1.dp, Ebb.Border, RoundedCornerShape(26.dp)).padding(20.dp), content = content)
    }
}

@Composable
fun MinutesDialog(title: String, initial: Int, min: Int, max: Int, step: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var v by remember { mutableIntStateOf(initial.coerceIn(min, max)) }
    EbbDialog(onDismiss) {
        Text(title, style = T.title)
        Text(Fmt.minutes(v), style = T.big.copy(fontSize = 34.sp), color = Ebb.Teal, modifier = Modifier.padding(vertical = 12.dp))
        EbbSlider((v - min).toFloat() / (max - min), { v = min + ((it * (max - min)) / step).roundToInt() * step }, steps = (max - min) / step)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Cancel", onDismiss, kind = BtnKind.Ghost, modifier = Modifier.weight(1f))
            PillButton("Done", { onPick(v) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun CategoryDialog(current: Category, customName: String, onDismiss: () -> Unit, onPick: (Category) -> Unit) {
    EbbDialog(onDismiss) {
        Text("Category", style = T.title)
        Spacer(Modifier.height(10.dp))
        Category.entries.forEach { c ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(c) }.padding(vertical = 11.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(c.color(), 10.dp); Spacer(Modifier.width(12.dp))
                Text(if (c == Category.CUSTOM) customName else c.label, style = T.bodyStrong, modifier = Modifier.weight(1f))
                if (c == current) Icon(EbbIcons.Check, null, tint = Ebb.Teal, modifier = Modifier.size(18.dp))
            }
        }
    }
}
