package com.greywolf.ebb.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.ui.theme.Ebb
import com.greywolf.ebb.ui.theme.T
import kotlin.math.max
import kotlin.math.min

/** Donut of category slices. Sweeps in on enter. */
@Composable
fun CategoryRing(slices: List<Pair<Color, Float>>, modifier: Modifier = Modifier, stroke: Dp = 15.dp, key: Any? = Unit, content: @Composable () -> Unit) {
    val p = drawInProgress(key, 1100)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val r = size.minDimension / 2 - sw / 2
            val tl = Offset(center.x - r, center.y - r)
            drawCircle(Ebb.Track, r, center, style = Stroke(sw))
            val total = slices.sumOf { it.second.toDouble() }.toFloat()
            if (total <= 0f) return@Canvas
            val gap = if (slices.count { it.second > 0 } > 1) 14f else 0f
            var start = -90f
            val sweepAll = 360f * p
            for ((c, v) in slices) {
                if (v <= 0f) continue
                val full = 360f * v / total
                val visible = min(full, max(0f, sweepAll - (start + 90f)))
                if (visible > gap) drawArc(c, start + gap / 2, visible - gap, false, tl, Size(2 * r, 2 * r), style = Stroke(sw, cap = StrokeCap.Round))
                start += full
            }
        }
        content()
    }
}

/** Progress ring (balance score, focus timer). */
@Composable
fun ProgressRing(fraction: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 6.dp, track: Color = Ebb.Track, key: Any? = Unit, animateIn: Boolean = true, content: @Composable () -> Unit = {}) {
    val p = if (animateIn) drawInProgress(key, 1000) else 1f
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val r = size.minDimension / 2 - sw / 2
            drawCircle(track, r, center, style = Stroke(sw))
            drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f) * p, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(sw, cap = StrokeCap.Round))
        }
        content()
    }
}

data class BarSpec(val label: String, val value: Float, val highlight: Boolean = false)

/** Rounded bars with an optional dashed average line. Bars grow in with a stagger. */
@Composable
fun BarChart(
    bars: List<BarSpec>,
    modifier: Modifier = Modifier,
    avg: Float? = null,
    base: Color = Color(0xFF262C3C),
    highlight: Brush = Brush.verticalGradient(listOf(Ebb.Teal, Color(0xFF2FA68A))),
    barWidthFraction: Float = 0.62f,
    showLabels: Boolean = true,
    key: Any? = Unit,
    chartHeight: Dp = 150.dp,
) {
    val p = drawInProgress(key, 900)
    val maxV = max(bars.maxOfOrNull { it.value } ?: 0f, avg ?: 0f).coerceAtLeast(1f)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(chartHeight)) {
            val n = bars.size.coerceAtLeast(1)
            val slot = size.width / n
            val bw = slot * barWidthFraction
            bars.forEachIndexed { i, b ->
                val stagger = ((p * 1.4f) - i * (0.4f / n)).coerceIn(0f, 1f)
                val h = (b.value / maxV) * size.height * stagger
                val x = i * slot + (slot - bw) / 2
                val rr = CornerRadius(min(bw / 2, 14.dp.toPx()))
                if (b.highlight) drawRoundRect(highlight, Offset(x, size.height - h), Size(bw, h), rr)
                else drawRoundRect(base, Offset(x, size.height - h), Size(bw, h), rr)
            }
            if (avg != null && avg > 0) {
                val y = size.height - (avg / maxV) * size.height
                drawLine(Color(0xFF4A5368), Offset(0f, y), Offset(size.width * p, y), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
            }
        }
        if (showLabels) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                bars.forEach { b ->
                    Text(b.label, style = T.small.copy(fontSize = 12.sp, fontWeight = FontWeight(if (b.highlight) 700 else 500)),
                        color = if (b.highlight) Ebb.Text else Ebb.Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
                }
            }
        }
    }
}

/** Horizontal stacked bar for category split. */
@Composable
fun StackedBar(parts: List<Pair<Color, Float>>, modifier: Modifier = Modifier, key: Any? = Unit) {
    val p = drawInProgress(key, 900)
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val total = parts.sumOf { it.second.toDouble() }.toFloat()
        if (total <= 0f) { drawRoundRect(Ebb.Track, cornerRadius = CornerRadius(6.dp.toPx())); return@Canvas }
        val gap = 4.dp.toPx()
        var x = 0f
        val avail = size.width * p - gap * (parts.size - 1).coerceAtLeast(0)
        parts.forEach { (c, v) ->
            val w = avail * v / total
            if (w > 0.5f) drawRoundRect(c, Offset(x, 0f), Size(w, size.height), CornerRadius(4.dp.toPx()))
            x += w + gap
        }
    }
}

/** rows × cols intensity grid (0..1). */
@Composable
fun Heatmap(grid: List<FloatArray>, modifier: Modifier = Modifier, key: Any? = Unit) {
    val p = drawInProgress(key, 900)
    Canvas(modifier.fillMaxWidth().height((grid.size * 33).dp.coerceAtMost(240.dp))) {
        if (grid.isEmpty()) return@Canvas
        val cols = grid.first().size
        val gap = 6.dp.toPx()
        val cw = (size.width - gap * (cols - 1)) / cols
        val ch = (size.height - gap * (grid.size - 1)) / grid.size
        val cell = min(cw, ch)
        val low = Color(0xFF171C27)
        grid.forEachIndexed { r, row ->
            row.forEachIndexed { c, v ->
                val reveal = ((p * 1.5f) - c * 0.04f).coerceIn(0f, 1f)
                val t = (v * reveal).coerceIn(0f, 1f)
                val color = if (t < 0.04f) low else lerp(Color(0xFF1B3A37), Ebb.Teal, t).copy(alpha = 0.35f + 0.65f * t)
                drawRoundRect(color, Offset(c * (cw + gap), r * (ch + gap)), Size(cw, ch), CornerRadius(6.dp.toPx()))
            }
        }
        cell.let { }
    }
}
