package com.greywolf.ebb.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.greywolf.ebb.data.AppInfo
import com.greywolf.ebb.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ---------- Shared-element plumbing ----------
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Container-transform between an app row/card and the App detail header. No-op without a shared scope (previews, tests). */
@Composable
fun Modifier.sharedBounds(key: String): Modifier {
    val s = LocalSharedScope.current ?: return this
    val a = LocalNavAnimScope.current ?: return this
    if (LocalReduceMotion.current) return this
    return with(s) {
        this@sharedBounds.sharedBounds(
            rememberSharedContentState(key), animatedVisibilityScope = a,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.85f, stiffness = 380f) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}

@Composable
fun Modifier.sharedElement(key: String): Modifier {
    val s = LocalSharedScope.current ?: return this
    val a = LocalNavAnimScope.current ?: return this
    if (LocalReduceMotion.current) return this
    return with(s) {
        this@sharedElement.sharedElement(
            rememberSharedContentState(key), animatedVisibilityScope = a,
            boundsTransform = { _, _ -> spring(dampingRatio = 0.85f, stiffness = 380f) },
        )
    }
}

// ---------- Surfaces ----------
val CardShape = RoundedCornerShape(22.dp)

@Composable
fun EbbCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    color: Color = Ebb.Card,
    brush: Brush? = null,
    borderColor: Color = Ebb.Border,
    shape: androidx.compose.ui.graphics.Shape = CardShape,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.98f else 1f, Motion.bouncy(), label = "cardPress")
    var m = modifier.graphicsLayer { scaleX = sc; scaleY = sc }.clip(shape)
    m = if (brush != null) m.background(brush) else m.background(color)
    m = m.border(1.dp, borderColor, shape)
    if (onClick != null) m = m.clickable(interactionSource = src, indication = androidx.compose.material3.ripple(color = Ebb.Text), onClick = onClick)
    Column(m.padding(padding), content = content)
}

enum class BtnKind { Primary, Ghost, Light, Amber, Indigo, Danger, Outline }

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: BtnKind = BtnKind.Primary,
    enabled: Boolean = true,
    height: Dp = 42.dp,
    fontSize: Int = 13,
    leading: ImageVector? = null,
) {
    val (bg, fg) = when (kind) {
        BtnKind.Primary -> Ebb.Teal to Ebb.TealInk
        BtnKind.Ghost -> Ebb.Ghost to Ebb.GhostText
        BtnKind.Light -> Color(0xFFEEF0F7) to Color(0xFF151824)
        BtnKind.Amber -> Ebb.Amber to Color(0xFF2A1C04)
        BtnKind.Indigo -> Ebb.IndigoLight to Color(0xFF111530)
        BtnKind.Danger -> Color(0x33FF6B6B) to Color(0xFFFF9E9E)
        BtnKind.Outline -> Color.Transparent to Ebb.Text
    }
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.95f else 1f, Motion.bouncy(), label = "btn")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .height(height)
            .graphicsLayer { scaleX = sc; scaleY = sc; alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(bg)
            .then(if (kind == BtnKind.Outline) Modifier.border(1.5.dp, Ebb.Sub.copy(alpha = 0.55f), CircleShape) else Modifier)
            .clickable(src, androidx.compose.material3.ripple(color = fg), enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
            }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { Icon(leading, null, tint = fg, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
            Text(text, style = T.button.copy(fontSize = fontSize.sp), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

enum class Tone { Teal, Coral, Indigo, Amber, Pink, Neutral }

@Composable
fun Chip(text: String, tone: Tone = Tone.Teal, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val (bg, fg) = when (tone) {
        Tone.Teal -> Ebb.Teal.copy(alpha = 0.12f) to Ebb.Teal
        Tone.Coral -> Color(0xFFFF8C6B).copy(alpha = 0.13f) to Ebb.CoralLight
        Tone.Indigo -> Ebb.Indigo.copy(alpha = 0.14f) to Ebb.IndigoLight
        Tone.Amber -> Ebb.Amber.copy(alpha = 0.14f) to Ebb.Amber
        Tone.Pink -> Ebb.Pink.copy(alpha = 0.16f) to Color(0xFFF08DB3)
        Tone.Neutral -> Ebb.Ghost to Ebb.Sub
    }
    Row(
        modifier.clip(CircleShape).background(bg).padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(5.dp)) }
        Text(text, style = T.small.copy(fontWeight = FontWeight(600)), color = fg, maxLines = 1)
    }
}

// ---------- Segmented control with a spring pill ----------
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    bg: Color = Ebb.Card,
    pill: Color = Ebb.Ghost,
    fontSize: Int = 14,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val segW = if (options.isEmpty()) 0f else (size.width - with(density) { 8.dp.toPx() }) / options.size
    val x by animateFloatAsState(segW * selected, Motion.spring(Spring.StiffnessMedium, 0.75f), label = "seg")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.height(height).clip(CircleShape).background(bg).border(1.dp, Ebb.Border, CircleShape)
            .onSizeChanged { size = it }.padding(4.dp)
    ) {
        if (segW > 0) Box(
            Modifier.graphicsLayer { translationX = x }.width(with(density) { segW.toDp() }).fillMaxHeight()
                .clip(CircleShape).background(pill)
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                val c by animateColorAsState(if (i == selected) Ebb.Text else Ebb.Muted, label = "segc")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, null) { if (i != selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) { Text(o, style = T.label.copy(fontSize = fontSize.sp, fontWeight = FontWeight(if (i == selected) 650 else 550)), color = c, maxLines = 1) }
            }
        }
    }
}

// ---------- Toggle ----------
@Composable
fun EbbToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val t by animateFloatAsState(if (checked) 1f else 0f, Motion.bouncy(), label = "tog")
    val track by animateColorAsState(if (checked) Ebb.Teal else Ebb.ToggleOff, label = "togc")
    val thumb by animateColorAsState(if (checked) Ebb.TealInk else Ebb.Muted, label = "togt")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.size(48.dp, 28.dp).clip(CircleShape).background(track)
            .clickable(remember { MutableInteractionSource() }, null) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onChange(!checked) }
            .padding(4.dp)
    ) {
        Box(Modifier.graphicsLayer { translationX = t * 20.dp.toPx(); val s = 1f + 0.08f * (1 - kotlin.math.abs(t - 0.5f) * 2); scaleX = s; scaleY = s }
            .size(20.dp).clip(CircleShape).background(thumb))
    }
}

/** Title + subtitle + toggle row used on normal pages ("simple toggles stay on normal pages"). */
@Composable
fun ToggleRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    // The whole row toggles (not just the little switch), and reads as one switch to TalkBack.
    Row(
        modifier.fillMaxWidth().toggleable(checked, remember { MutableInteractionSource() }, null, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.bodyStrong.copy(fontSize = 15.sp))
            if (sub != null) Text(sub, style = T.small, color = Ebb.Muted, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        EbbToggle(checked, onChange)
    }
}

// ---------- Slider ----------
/** Custom slider: value in [0,1]. Snaps via [steps] (0 = continuous). Thumb grows while dragging (spring). */
@Composable
fun EbbSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, steps: Int = 0, color: Color = Ebb.Teal) {
    var w by remember { mutableStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    val shown by animateFloatAsState(value, Motion.spring(Spring.StiffnessHigh, 0.9f), label = "sl")
    val thumbScale by animateFloatAsState(if (dragging) 1.25f else 1f, Motion.bouncy(), label = "slt")
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    fun snap(f: Float): Float {
        val c = f.coerceIn(0f, 1f)
        return if (steps > 0) (c * steps).roundToInt() / steps.toFloat() else c
    }
    val latest by rememberUpdatedState(value)
    Box(
        modifier.fillMaxWidth().height(28.dp).onSizeChanged { w = it.width }
            .pointerInput(steps) {
                detectTapGestures { o -> onChange(snap(o.x / w)) }
            }
            .pointerInput(steps) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false }, onDragCancel = { dragging = false },
                ) { ch, _ ->
                    val n = snap(ch.position.x / w)
                    if (n != latest) { if (steps in 1..40) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onChange(n) }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Ebb.Track))
        Box(Modifier.fillMaxWidth(shown.coerceIn(0.001f, 1f)).height(6.dp).clip(CircleShape).background(color))
        val thumbPx = with(density) { 22.dp.toPx() }
        Box(
            Modifier.graphicsLayer { translationX = shown * (w - thumbPx); scaleX = thumbScale; scaleY = thumbScale }
                .size(22.dp).clip(CircleShape).background(Color(0xFFE9ECF5))
        )
    }
}

// ---------- Small pieces ----------
@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    // Three tiles share a row, so their text grows with the system font size only up to 1.15x (labels like
    // "Notifications" were cut off at 1.3x); anything longer still ellipsizes.
    val fs = LocalDensity.current.fontScale
    val cap = if (fs > 1.15f) 1.15f / fs else 1f
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Ebb.Card).border(1.dp, Ebb.Border, RoundedCornerShape(18.dp)).padding(12.dp)) {
        Text(value, style = T.stat.copy(fontSize = T.stat.fontSize * cap), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = T.tiny.copy(fontSize = T.tiny.fontSize * cap), color = Ebb.Muted, modifier = Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SectionHeader(text: String, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = T.label, color = Ebb.Sub, modifier = Modifier.weight(1f))
        if (action != null) Text(action, style = T.label.copy(fontWeight = FontWeight(600)), color = Ebb.Teal,
            modifier = Modifier.clip(CircleShape).clickable { onAction?.invoke() }.padding(horizontal = 4.dp, vertical = 2.dp))
    }
}

@Composable
fun ScreenHeader(sub: String, title: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(sub, style = T.body.copy(fontSize = 13.sp), color = Ebb.Muted)
            Text(title, style = T.h1, modifier = Modifier.padding(top = 2.dp))
        }
        trailing?.invoke()
    }
}

/** A number that counts up from 0 the first time it appears (instant with reduce motion). */
@Composable
fun animatedCount(target: Long, key: Any? = Unit, durationMs: Int = 900): Long {
    val reduce = LocalReduceMotion.current || LocalInspectionMode.current
    val anim = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key, reduce) { if (!reduce) anim.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing)) }
    return (target * anim.value).toLong()
}

/** 0→1 progress for "draw in on enter" charts. */
@Composable
fun drawInProgress(key: Any? = Unit, durationMs: Int = 800, delayMs: Int = 80): Float {
    val reduce = LocalReduceMotion.current || LocalInspectionMode.current
    val anim = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key, reduce) { if (!reduce) { anim.snapTo(0f); anim.animateTo(1f, tween(durationMs, delayMs, FastOutSlowInEasing)) } }
    return anim.value
}

// ---------- App icons ----------
private val iconCache = LruCache<String, ImageBitmap>(80)

/** Mockup-style tile colors for well-known apps when the real icon is unavailable (tests/previews). */
private fun fallbackColor(pkg: String): Color = when {
    pkg.contains("youtube") -> Color(0xFFF03A2E)
    pkg.contains("discord") -> Color(0xFF5865F2)
    pkg.contains("instagram") -> Color(0xFFD6407D)
    pkg.contains("spotify") -> Color(0xFF1DB954)
    pkg.contains("vex") -> Color(0xFF2E8BFF)
    pkg.contains("snapchat") -> Color(0xFFF5C400)
    pkg.contains("chrome") -> Color(0xFF3B82F6)
    else -> Color(0xFF3A4256 + (pkg.hashCode() and 0x3F3F3F).toLong())
}

@Composable
fun AppIcon(pkg: String, label: String, size: Dp = 36.dp, corner: Dp = 11.dp, grayscale: Boolean = false, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState<ImageBitmap?>(iconCache.get(pkg), pkg) {
        if (value == null && !inPreview) value = withContext(Dispatchers.IO) {
            runCatching {
                AppInfo.get(ctx).icon(pkg)?.toBitmap(px.coerceAtLeast(48), px.coerceAtLeast(48), Bitmap.Config.ARGB_8888)?.asImageBitmap()
            }.getOrNull()?.also { iconCache.put(pkg, it) }
        }
    }
    val filter = if (grayscale) androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) else null
    val b = bmp
    if (b != null) {
        Image(b, label, modifier.size(size).clip(RoundedCornerShape(corner)).graphicsLayer { alpha = if (grayscale) 0.45f else 1f }, colorFilter = filter)
    } else {
        val base = fallbackColor(pkg)
        val c = if (grayscale) Color(0xFF2A2F3B) else base
        Box(modifier.size(size).clip(RoundedCornerShape(corner)).background(c), contentAlignment = Alignment.Center) {
            if (pkg.contains("youtube")) Icon(EbbIcons.Play, null, tint = if (grayscale) Ebb.Muted else Color.White, modifier = Modifier.size(size * 0.5f))
            else Text(label.take(1).uppercase(), style = TextStyle(fontFamily = Inter, fontWeight = FontWeight(800), fontSize = (size.value * 0.42f).sp),
                color = if (grayscale) Ebb.Muted else Color.White)
        }
    }
}

/**
 * Shared-element key for an app row that opens App detail. [origin] names the list the row sits in ("today", "timer", "all"),
 * so the same app shown in two lists (or twice in one) never shares a key. Duplicate keys inside one SharedTransitionLayout
 * make Compose treat the rows as a matched pair: one of them is drawn at the other's bounds and its own slot stays blank
 * (the 1.1.0 "blank lock card" bug).
 */
fun appSharedKey(origin: String, pkg: String) = "$origin:$pkg"

/**
 * A row with an app icon, its name, and a right-hand value. Container-transforms into App detail when [sharedKey] is set
 * (see [appSharedKey]); rows that open something else (lock setup) pass null and take no part in shared transitions.
 */
@Composable
fun AppRow(
    pkg: String, label: String, value: String, sub: String? = null, onClick: () -> Unit, modifier: Modifier = Modifier,
    progress: Float? = null, progressColor: Color = Ebb.Teal, valueSuffix: String? = null, sharedKey: String? = null,
) {
    val rowShared = if (sharedKey != null) Modifier.sharedBounds("app-$sharedKey") else Modifier
    val iconShared = if (sharedKey != null) Modifier.sharedElement("icon-$sharedKey") else Modifier
    Row(
        modifier.fillMaxWidth().then(rowShared).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(pkg, label, modifier = iconShared)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = T.bodyStrong.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (value.isNotEmpty() || valueSuffix != null) {
                    Spacer(Modifier.width(8.dp))
                    // One Text for "used / limit" so the two parts can never be laid over each other.
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(value)
                            if (valueSuffix != null) withStyle(androidx.compose.ui.text.SpanStyle(color = Ebb.Muted, fontSize = 13.sp, fontWeight = FontWeight(450))) { append(" / $valueSuffix") }
                        },
                        style = T.bodyStrong.copy(fontSize = 14.sp), color = Ebb.Text, maxLines = 1, softWrap = false,
                    )
                }
            }
            if (sub != null) Text(sub, style = T.small, color = Ebb.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            if (progress != null) {
                Spacer(Modifier.height(10.dp))
                val p = drawInProgress(pkg)
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Ebb.Track)) {
                    Box(Modifier.fillMaxWidth((progress * p).coerceIn(0.001f, 1f)).fillMaxHeight().clip(CircleShape).background(progressColor))
                }
            }
        }
    }
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) = Box(Modifier.size(size).clip(CircleShape).background(color))

@Composable
fun Avatar(initial: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Ebb.Teal, Ebb.Indigo), Offset.Zero, Offset(100f, 100f)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(initial, style = T.label.copy(fontSize = 14.sp, fontWeight = FontWeight(700)), color = Ebb.Bg) }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Text(text, style = T.body, color = Ebb.Muted, textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth().padding(24.dp))
}

@Composable
fun IconCircleButton(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Ebb.Text, desc: String? = null) {
    Box(modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp))
    }
}
