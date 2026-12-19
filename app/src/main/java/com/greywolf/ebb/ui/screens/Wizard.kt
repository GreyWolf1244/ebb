package com.greywolf.ebb.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.core.*
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*

/** Shared chrome for every step-by-step setup: progress bar, one step at a time sliding sideways with a spring, Back/Next. */
@Composable
fun WizardScaffold(
    header: String,
    step: Int,
    total: Int,
    onClose: () -> Unit,
    onStep: (Int) -> Unit,
    finishLabel: String,
    onFinish: () -> Unit,
    nextEnabled: Boolean = true,
    content: @Composable (Int) -> Unit,
) {
    var lastDir by remember { mutableIntStateOf(1) }
    val go: (Int) -> Unit = { t -> lastDir = if (t > step) 1 else -1; onStep(t) }
    BackHandler(step > 0) { go(step - 1) }
    Column(Modifier.fillMaxSize().background(Ebb.Bg).systemBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            IconCircleButton(EbbIcons.Close, onClose, Modifier.align(Alignment.CenterStart), tint = Ebb.GhostText, desc = "Close")
            Text(header, style = T.small.copy(fontSize = 14.sp), color = Ebb.Sub, modifier = Modifier.align(Alignment.Center))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { i ->
                val c by animateColorAsState(if (i <= step) Ebb.Teal else Ebb.Track, Motion.tween(350), label = "wp")
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(c))
            }
        }
        AnimatedContent(
            step, Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val d = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(0.86f, 420f)) { it * d } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(spring(0.86f, 420f)) { -it * d / 2 } + fadeOut(tween(160)))
            }, label = "wizard",
        ) { s -> Box(Modifier.fillMaxSize().padding(horizontal = 20.dp)) { content(s) } }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Back", { if (step == 0) onClose() else go(step - 1) }, kind = BtnKind.Ghost, height = 54.dp, fontSize = 15, modifier = Modifier.width(96.dp))
            PillButton(if (step == total - 1) finishLabel else "Next", { if (step == total - 1) onFinish() else go(step + 1) },
                Modifier.weight(1f), height = 54.dp, fontSize = 15, enabled = nextEnabled)
        }
    }
}

/** One step: label, title, one line of why, then 2–4 settings. */
@Composable
fun WizardStep(index: Int, total: Int, title: String, why: String, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val m = if (scroll) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxSize()
    Column(m.padding(top = 10.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text("Step ${index + 1} of $total", style = T.small.copy(fontSize = 13.sp, fontWeight = FontWeight(650)), color = Ebb.Teal)
            Text(title, style = T.h1.copy(fontSize = 27.sp, lineHeight = 32.sp), modifier = Modifier.padding(top = 4.dp))
            Text(why, style = T.body.copy(fontSize = 15.sp, lineHeight = 22.sp), color = Ebb.Sub, modifier = Modifier.padding(top = 8.dp))
        }
        content()
    }
}

@Composable
fun ChoiceCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    val border by animateColorAsState(if (selected) Ebb.Teal else Ebb.Border, label = "cb")
    val bg by animateColorAsState(if (selected) Color(0xFF12241F) else Ebb.Card, label = "cbg")
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(bg).border(1.5.dp, border, CardShape).clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = Ebb.Text, modifier = Modifier.size(22.dp).padding(top = 1.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.bodyStrong.copy(fontSize = 16.sp))
            Text(body, style = T.small.copy(fontSize = 13.5.sp, lineHeight = 19.sp), color = Ebb.Muted, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(10.dp))
        RadioDot(selected)
    }
}

@Composable
fun RadioDot(selected: Boolean) {
    val inner by animateFloatAsState(if (selected) 1f else 0f, Motion.bouncy(), label = "rd")
    Box(Modifier.size(24.dp).clip(CircleShape).border(2.dp, if (selected) Ebb.Teal else Color(0xFF3A4152), CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size((12 * inner).dp).clip(CircleShape).background(Ebb.Teal))
    }
}

@Composable
fun SliderCard(title: String, value: String, sub: String?, fraction: Float, onFraction: (Float) -> Unit, minLabel: String, maxLabel: String, steps: Int) {
    EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = T.bodyStrong.copy(fontSize = 16.sp), modifier = Modifier.weight(1f))
            AnimatedContent(value, transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "sv") {
                Text(it, style = T.bodyStrong.copy(fontSize = 16.sp, fontWeight = FontWeight(700)), color = Ebb.Teal)
            }
        }
        if (sub != null) Text(sub, style = T.small.copy(fontSize = 13.sp), color = Ebb.Muted, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(10.dp))
        EbbSlider(fraction, onFraction, steps = steps)
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            Text(minLabel, style = T.small, color = Ebb.Muted, modifier = Modifier.weight(1f))
            Text(maxLabel, style = T.small, color = Ebb.Muted)
        }
    }
}

@Composable
fun SegCard(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, sub: String? = null) {
    EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Text(title, style = T.bodyStrong.copy(fontSize = 16.sp))
        if (sub != null) Text(sub, style = T.small.copy(fontSize = 13.sp), color = Ebb.Muted, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp))
        Segmented(options, selected, onSelect, Modifier.fillMaxWidth(), height = 44.dp, bg = Color(0xFF10131B), fontSize = 13)
    }
}

@Composable
fun ToggleCard(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) { ToggleRow(title, sub, checked, onChange) }
}

@Composable
fun DaysPicker(mask: Int, onChange: (Int) -> Unit) {
    // Display order S M T W T F S; bits are Mon=0..Sun=6.
    val order = listOf(6, 0, 1, 2, 3, 4, 5)
    val letters = listOf("S", "M", "T", "W", "T", "F", "S")
    EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Text("Days", style = T.bodyStrong.copy(fontSize = 16.sp))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            order.forEachIndexed { i, bit ->
                val on = mask and (1 shl bit) != 0
                val bg by animateColorAsState(if (on) Ebb.Teal else Ebb.Ghost, label = "day")
                val sc by animateFloatAsState(if (on) 1f else 0.94f, Motion.bouncy(), label = "days")
                Box(
                    Modifier.weight(1f).aspectRatio(1f).graphicsLayerScale(sc).clip(RoundedCornerShape(14.dp)).background(bg)
                        .clickable { onChange(mask xor (1 shl bit)) },
                    contentAlignment = Alignment.Center,
                ) { Text(letters[i], style = T.bodyStrong.copy(fontSize = 15.sp, fontWeight = FontWeight(700)), color = if (on) Ebb.TealInk else Ebb.Sub) }
            }
        }
    }
}

fun Modifier.graphicsLayerScale(s: Float): Modifier = this.scale(s)

@Composable
fun TimeCards(from: Int, until: Int, onFrom: (Int) -> Unit, onUntil: (Int) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("From" to from, "Until" to until).forEachIndexed { i, (l, v) ->
            EbbCard(Modifier.weight(1f), padding = 16.dp, onClick = { editing = i }) {
                Text(l, style = T.small.copy(fontSize = 13.sp), color = Ebb.Muted)
                Text(Fmt.clock(v), style = T.title.copy(fontSize = 22.sp, fontWeight = FontWeight(700)), modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
    editing?.let { which ->
        TimeDialog(if (which == 0) from else until, { editing = null }) { m -> if (which == 0) onFrom(m) else onUntil(m); editing = null }
    }
}

@Composable
fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val st = rememberTimePickerState(initial / 60, initial % 60, false)
    EbbDialog(onDismiss) {
        TimePicker(
            st, colors = TimePickerDefaults.colors(
                clockDialColor = Ebb.Ghost, selectorColor = Ebb.Teal, containerColor = Ebb.Card,
                timeSelectorSelectedContainerColor = Ebb.Teal.copy(alpha = 0.2f), timeSelectorUnselectedContainerColor = Ebb.Ghost,
                timeSelectorSelectedContentColor = Ebb.Teal, timeSelectorUnselectedContentColor = Ebb.Text,
                periodSelectorSelectedContainerColor = Ebb.Teal.copy(alpha = 0.2f), periodSelectorSelectedContentColor = Ebb.Teal,
                periodSelectorUnselectedContentColor = Ebb.Sub, periodSelectorBorderColor = Ebb.Border,
                clockDialSelectedContentColor = Ebb.TealInk, clockDialUnselectedContentColor = Ebb.Text,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Cancel", onDismiss, kind = BtnKind.Ghost, modifier = Modifier.weight(1f))
            PillButton("Set", { onPick(st.hour * 60 + st.minute) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun ReviewCard(rows: List<Triple<String, String, Int>>, onJump: (Int) -> Unit) {
    EbbCard(Modifier.fillMaxWidth(), padding = 0.dp) {
        rows.forEachIndexed { i, (l, v, step) ->
            Row(
                Modifier.fillMaxWidth().clickable { onJump(step) }.padding(horizontal = 20.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(l, style = T.body.copy(fontSize = 14.sp), color = Ebb.Muted)
                Spacer(Modifier.width(12.dp))
                Text(v, style = T.bodyStrong.copy(fontSize = 14.5.sp), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Icon(EbbIcons.Chevron, null, tint = Ebb.Muted, modifier = Modifier.size(16.dp))
            }
            if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Ebb.Border)
        }
    }
}

@Composable
fun EstimateCard(text: String?) {
    if (text == null) return
    EbbCard(Modifier.fillMaxWidth(), color = Color(0xFF151A2C), borderColor = Color(0xFF262C45)) {
        Row {
            Icon(EbbIcons.Sparkle, null, tint = Ebb.IndigoLight, modifier = Modifier.size(14.dp).padding(top = 3.dp))
            Spacer(Modifier.width(8.dp))
            val parts = text.split("**")
            Text(buildAnnotatedString {
                parts.forEachIndexed { i, p -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight(700), color = Ebb.Text)) { append(p) } else append(p) }
            }, style = T.body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = Ebb.GhostText)
        }
    }
}

@Composable
fun TextFieldCard(title: String, value: String, onChange: (String) -> Unit, placeholder: String = "") {
    EbbCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Text(title, style = T.bodyStrong.copy(fontSize = 16.sp))
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ebb.Ghost).padding(14.dp)) {
            if (value.isEmpty()) Text(placeholder, style = T.body, color = Ebb.Muted)
            BasicTextField(value, onChange, singleLine = true, textStyle = T.body.copy(color = Ebb.Text, fontSize = 15.sp), cursorBrush = SolidColor(Ebb.Teal), modifier = Modifier.fillMaxWidth())
        }
    }
}
