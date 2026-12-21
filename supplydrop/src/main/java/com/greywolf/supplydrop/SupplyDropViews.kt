package com.greywolf.supplydrop

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.min
import kotlin.math.sin

/** The glass look, drawn in code (no blur: cheap on Android 11). */
object SupplyDropGlass {
    const val WHITE = 0xFFFFFFFF.toInt()
    const val SOFT = 0xC7FFFFFF.toInt()
    const val FAINT = 0x8CFFFFFF.toInt()

    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun withAlpha(c: Int, a: Float) = (c and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

    fun animationsOn(c: Context): Boolean = try {
        Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (_: Exception) { true }

    /** Frosted card: translucent white gradient, hairline light rim, optional accent tint, soft ripple. */
    fun card(c: Context, radiusDp: Float = 26f, tint: Int? = null, ripple: Boolean = false): android.graphics.drawable.Drawable {
        val top = tint?.let { withAlpha(it, 0.16f) } ?: 0x30FFFFFF
        val bottom = tint?.let { withAlpha(it, 0.06f) } ?: 0x14FFFFFF
        val g = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(c, radiusDp)
            setStroke(dp(c, 1f).toInt().coerceAtLeast(1), tint?.let { withAlpha(it, 0.35f) } ?: 0x40FFFFFF)
        }
        return if (ripple) RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), g, null) else g
    }

    /** The main gradient pill button. */
    fun pill(c: Context, accents: IntArray, enabled: Boolean): android.graphics.drawable.Drawable {
        val cols = if (enabled) accents.map { withAlpha(it, 0.92f) }.toIntArray() else intArrayOf(0x24FFFFFF, 0x18FFFFFF)
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cols).apply {
            cornerRadius = dp(c, 24f)
            setStroke(dp(c, 1f).toInt().coerceAtLeast(1), if (enabled) 0x66FFFFFF else 0x30FFFFFF)
        }
        return RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null)
    }
}

/**
 * The Supply Drop glyph: a crate under a parachute, in the host's accent gradient. [falling] makes it sway gently
 * (while a drop is downloading or being checked); [landed] adds a little glow ring under the crate.
 */
class SupplyDropGlyphView(context: Context, private val accents: IntArray) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private var phase = 0f
    private var anim: ValueAnimator? = null
    var circle = true
        set(v) { field = v; invalidate() }
    var landed = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var falling = false
        set(v) { if (field != v) { field = v; updateAnim() } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateAnim() }
    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    private fun updateAnim() {
        if (falling && isAttachedToWindow && SupplyDropGlass.animationsOn(context)) {
            if (anim == null) anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2400; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
                addUpdateListener { phase = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { anim?.cancel(); anim = null; phase = 0f; invalidate() }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val s = min(w, h)
        val cx = w / 2f; val cy = h / 2f
        if (circle) {
            disc.shader = LinearGradient(0f, 0f, w, h, SupplyDropGlass.withAlpha(accents[0], 0.30f),
                SupplyDropGlass.withAlpha(accents[accents.size - 1], 0.18f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, s / 2f, disc)
            line.color = 0x40FFFFFF; line.strokeWidth = s * 0.02f
            canvas.drawCircle(cx, cy, s / 2f - line.strokeWidth, line)
        }
        val u = s * (if (circle) 0.62f else 0.9f)      // glyph box
        val sway = if (falling) sin(phase * 2 * Math.PI).toFloat() else 0f
        val bob = if (falling) sin(phase * 4 * Math.PI).toFloat() * u * 0.025f else 0f
        canvas.save()
        canvas.translate(cx, cy - u * 0.02f + bob)
        canvas.rotate(sway * 7f, 0f, -u * 0.45f)
        val grad = LinearGradient(-u / 2, -u / 2, u / 2, u / 2, accents, null, Shader.TileMode.CLAMP)
        // canopy: a dome with three scallops along the bottom edge
        val cw = u * 0.86f; val ch = u * 0.36f; val top = -u * 0.5f
        path.reset()
        rect.set(-cw / 2, top, cw / 2, top + ch * 2)
        path.arcTo(rect, 180f, 180f, false)
        val sc = cw / 3f
        for (i in 0 until 3) {
            val x2 = cw / 2 - sc * i; val x1 = x2 - sc
            rect.set(x1, top + ch - sc * 0.32f, x2, top + ch + sc * 0.32f)
            path.arcTo(rect, 0f, -180f, false)
        }
        path.close()
        fill.shader = grad; fill.alpha = 245
        canvas.drawPath(path, fill)
        // canopy ribs
        line.shader = null; line.color = 0x55FFFFFF; line.strokeWidth = u * 0.025f
        canvas.drawLine(-cw / 6, top + ch * 0.25f, -cw / 6, top + ch, line)
        canvas.drawLine(cw / 6, top + ch * 0.25f, cw / 6, top + ch, line)
        // cords
        val boxW = u * 0.42f; val boxTop = u * 0.06f; val boxH = u * 0.40f
        line.color = 0xCCFFFFFF.toInt(); line.strokeWidth = u * 0.022f
        canvas.drawLine(-cw / 2 + u * 0.02f, top + ch, -boxW / 2, boxTop, line)
        canvas.drawLine(cw / 2 - u * 0.02f, top + ch, boxW / 2, boxTop, line)
        canvas.drawLine(0f, top + ch + sc * 0.3f, 0f, boxTop, line)
        // crate with planks
        rect.set(-boxW / 2, boxTop, boxW / 2, boxTop + boxH)
        fill.shader = null; fill.color = 0xF2FFFFFF.toInt()
        canvas.drawRoundRect(rect, u * 0.05f, u * 0.05f, fill)
        line.color = SupplyDropGlass.withAlpha(accents[0], 0.95f); line.strokeWidth = u * 0.03f
        line.shader = grad
        val inset = u * 0.05f
        canvas.drawLine(-boxW / 2 + inset, boxTop + inset, boxW / 2 - inset, boxTop + boxH - inset, line)
        canvas.drawLine(-boxW / 2 + inset, boxTop + boxH / 2, boxW / 2 - inset, boxTop + boxH / 2, line)
        line.shader = null
        canvas.restore()
        if (landed) {
            line.color = SupplyDropGlass.withAlpha(accents[0], 0.7f); line.strokeWidth = u * 0.03f
            rect.set(cx - u * 0.32f, cy + u * 0.47f, cx + u * 0.32f, cy + u * 0.55f)
            canvas.drawOval(rect, line)
        }
    }
}

/** Gradient progress bar; [fraction] < 0 = indeterminate (a moving shimmer). */
class SupplyDropProgressView(context: Context, private val accents: IntArray) : View(context) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FFFFFF }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var shown = 0f
    private var shimmer = 0f
    private var anim: ValueAnimator? = null
    var fraction: Float = 0f
        set(v) {
            field = v
            if (v < 0) startShimmer() else { anim?.cancel(); anim = null; glideTo(v) }
        }

    private fun glideTo(v: Float) {
        if (!SupplyDropGlass.animationsOn(context) || !isAttachedToWindow) { shown = v; invalidate(); return }
        val from = shown
        ValueAnimator.ofFloat(from, v).apply {
            duration = 160; addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start()
        }
    }

    private fun startShimmer() {
        if (anim != null) return
        if (!SupplyDropGlass.animationsOn(context)) { shimmer = 0.5f; invalidate(); return }
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { shimmer = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat(); val w = width.toFloat(); val rad = h / 2
        r.set(0f, 0f, w, h); canvas.drawRoundRect(r, rad, rad, track)
        bar.shader = LinearGradient(0f, 0f, w, 0f, accents, null, Shader.TileMode.CLAMP)
        if (fraction < 0) {
            val seg = w * 0.32f; val x = -seg + (w + seg) * shimmer
            r.set(maxOf(0f, x), 0f, minOf(w, x + seg), h)
        } else r.set(0f, 0f, maxOf(h, w * shown), h)
        canvas.drawRoundRect(r, rad, rad, bar)
    }
}

/** A glass pill switch whose gradient sweeps in behind a springy thumb. */
class SupplyDropSwitch(context: Context, private val accents: IntArray) : View(context) {
    private val trackOff = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2EFFFFFF }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x50FFFFFF }
    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val r = RectF()
    private var pos = 0f
    var onChange: ((Boolean) -> Unit)? = null
    var checked = false
        private set

    init { isClickable = true; isFocusable = true; setOnClickListener { set(!checked, true); onChange?.invoke(checked) } }

    fun set(v: Boolean, animate: Boolean) {
        checked = v
        contentDescription = if (v) "On" else "Off"
        val target = if (v) 1f else 0f
        if (!animate || !SupplyDropGlass.animationsOn(context)) { pos = target; invalidate(); return }
        ValueAnimator.ofFloat(pos, target).apply {
            duration = 280; interpolator = OvershootInterpolator(1.6f)
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(SupplyDropGlass.dp(context, 50f).toInt(), SupplyDropGlass.dp(context, 30f).toInt())

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val rad = h / 2
        r.set(1f, 1f, w - 1, h - 1)
        canvas.drawRoundRect(r, rad, rad, trackOff)
        on.shader = LinearGradient(0f, 0f, w, 0f, accents, null, Shader.TileMode.CLAMP)
        on.alpha = (pos.coerceIn(0f, 1f) * 255).toInt()
        canvas.drawRoundRect(r, rad, rad, on)
        rim.strokeWidth = SupplyDropGlass.dp(context, 1f)
        canvas.drawRoundRect(r, rad, rad, rim)
        val tr = rad - SupplyDropGlass.dp(context, 4f)
        val x = rad + (w - 2 * rad) * pos
        canvas.drawCircle(x, h / 2, tr * (1f + 0.08f * sin(pos * Math.PI).toFloat()), thumb)
    }
}
