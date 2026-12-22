package com.greywolf.uplink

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
object UplinkGlass {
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
 * The Uplink glyph: an antenna sending out signal arcs, in the host's accent gradient. [transmitting] runs a pulse
 * through the arcs (while an update is being checked, downloaded or verified); [received] adds a little glow ring
 * under the mast.
 */
class UplinkGlyphView(context: Context, private val accents: IntArray) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private var phase = 0f
    private var anim: ValueAnimator? = null
    var circle = true
        set(v) { field = v; invalidate() }
    var received = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var transmitting = false
        set(v) { if (field != v) { field = v; updateAnim() } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateAnim() }
    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    private fun updateAnim() {
        if (transmitting && isAttachedToWindow && UplinkGlass.animationsOn(context)) {
            if (anim == null) anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1800; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
                addUpdateListener { phase = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { anim?.cancel(); anim = null; phase = 0f; invalidate() }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val s = min(w, h)
        val cx = w / 2f; val cy = h / 2f
        if (circle) {
            disc.shader = LinearGradient(0f, 0f, w, h, UplinkGlass.withAlpha(accents[0], 0.30f),
                UplinkGlass.withAlpha(accents[accents.size - 1], 0.18f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, s / 2f, disc)
            line.shader = null; line.color = 0x40FFFFFF; line.strokeWidth = s * 0.02f
            canvas.drawCircle(cx, cy, s / 2f - line.strokeWidth, line)
        }
        val u = s * (if (circle) 0.62f else 0.9f)      // glyph box
        canvas.save()
        canvas.translate(cx, cy)
        val grad = LinearGradient(-u / 2, -u / 2, u / 2, u / 2, accents, null, Shader.TileMode.CLAMP)
        val hy = -u * 0.12f                             // the antenna head
        // mast: a slim tripod from the head down to the base, with one cross brace
        val baseY = u * 0.44f; val baseW = u * 0.2f
        line.shader = null; line.color = 0xE6FFFFFF.toInt(); line.strokeWidth = u * 0.035f
        canvas.drawLine(0f, hy, -baseW, baseY, line)
        canvas.drawLine(0f, hy, baseW, baseY, line)
        val braceY = hy + (baseY - hy) * 0.62f; val braceX = baseW * 0.62f
        line.strokeWidth = u * 0.025f
        canvas.drawLine(-braceX, braceY, braceX, braceY, line)
        // signal arcs on both sides of the head; while receiving, a pulse travels in toward the head
        line.shader = grad; line.strokeWidth = u * 0.04f
        for (i in 1..3) {
            val r = u * (0.12f + 0.12f * i)
            val a = if (transmitting) {
                val pos = phase * 4f                    // outer arc lights first, then inward, then a beat of rest
                val d = kotlin.math.abs(pos - (4 - i))
                0.3f + 0.7f * (1f - d).coerceIn(0f, 1f)
            } else 1f
            line.alpha = (a * 255).toInt()
            rect.set(-r, hy - r, r, hy + r)
            canvas.drawArc(rect, 140f, 80f, false, line)
            canvas.drawArc(rect, -40f, 80f, false, line)
        }
        line.alpha = 255; line.shader = null
        // the head
        fill.shader = grad; fill.alpha = 255
        canvas.drawCircle(0f, hy, u * 0.075f, fill)
        fill.shader = null; fill.color = 0xF2FFFFFF.toInt()
        canvas.drawCircle(0f, hy, u * 0.035f, fill)
        canvas.restore()
        if (received) {
            line.color = UplinkGlass.withAlpha(accents[0], 0.7f); line.strokeWidth = u * 0.03f
            rect.set(cx - u * 0.32f, cy + u * 0.47f, cx + u * 0.32f, cy + u * 0.55f)
            canvas.drawOval(rect, line)
        }
    }
}

/** Gradient progress bar; [fraction] < 0 = indeterminate (a moving shimmer). */
class UplinkProgressView(context: Context, private val accents: IntArray) : View(context) {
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
        if (!UplinkGlass.animationsOn(context) || !isAttachedToWindow) { shown = v; invalidate(); return }
        val from = shown
        ValueAnimator.ofFloat(from, v).apply {
            duration = 160; addUpdateListener { shown = it.animatedValue as Float; invalidate() }; start()
        }
    }

    private fun startShimmer() {
        if (anim != null) return
        if (!UplinkGlass.animationsOn(context)) { shimmer = 0.5f; invalidate(); return }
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
class UplinkSwitch(context: Context, private val accents: IntArray) : View(context) {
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
        if (!animate || !UplinkGlass.animationsOn(context)) { pos = target; invalidate(); return }
        ValueAnimator.ofFloat(pos, target).apply {
            duration = 280; interpolator = OvershootInterpolator(1.6f)
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(UplinkGlass.dp(context, 50f).toInt(), UplinkGlass.dp(context, 30f).toInt())

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val rad = h / 2
        r.set(1f, 1f, w - 1, h - 1)
        canvas.drawRoundRect(r, rad, rad, trackOff)
        on.shader = LinearGradient(0f, 0f, w, 0f, accents, null, Shader.TileMode.CLAMP)
        on.alpha = (pos.coerceIn(0f, 1f) * 255).toInt()
        canvas.drawRoundRect(r, rad, rad, on)
        rim.strokeWidth = UplinkGlass.dp(context, 1f)
        canvas.drawRoundRect(r, rad, rad, rim)
        val tr = rad - UplinkGlass.dp(context, 4f)
        val x = rad + (w - 2 * rad) * pos
        canvas.drawCircle(x, h / 2, tr * (1f + 0.08f * sin(pos * Math.PI).toFloat()), thumb)
    }
}
