package com.greywolf.supplydrop

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The Supply Drop screen as an embeddable view: the hero card (crate glyph, "<app> <version>", status, progress,
 * release notes, the one main button), the settings card (Check automatically, last checked, channel) and the trust
 * line. Needs [SupplyDrop.init] first and an Activity context (for the install screens). Host it in a ScrollView.
 */
class SupplyDropPanel(context: Context) : LinearLayout(context) {
    private val cfg = SupplyDrop.config
    private val accents = cfg.accentColors
    private fun dp(v: Float) = SupplyDropGlass.dp(context, v)
    private fun dpi(v: Float) = dp(v).toInt()

    private val glyph = SupplyDropGlyphView(context, accents)
    private val label = text(11.5f, SupplyDropGlass.withAlpha(accents[0], 0.95f), medium = true).apply {
        text = SupplyDropText.NAME.uppercase(); letterSpacing = 0.12f
    }
    private val title = text(22f, SupplyDropGlass.WHITE, medium = true).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END }
    private val status = text(14f, SupplyDropGlass.SOFT)
    private val progress = SupplyDropProgressView(context, accents)
    private val notesBox = LinearLayout(context).apply { orientation = VERTICAL }
    private val notesTitle = text(12.5f, SupplyDropGlass.FAINT, medium = true)
    private val notesList = LinearLayout(context).apply { orientation = VERTICAL }
    private val button = text(15.5f, 0xFF10131F.toInt(), medium = true).apply {
        gravity = Gravity.CENTER; isClickable = true; isFocusable = true
        setPadding(dpi(18f), 0, dpi(18f), 0)
    }
    private val checkedLine = text(13f, SupplyDropGlass.FAINT)
    private val autoSwitch = SupplyDropSwitch(context, accents)

    /** The hero card (where a host's search for "update" should land). */
    val checkRow: View
    /** The "Check automatically" row. */
    val autoRow: View

    private val listener: (SupplyDropState) -> Unit = { render(it, animate = true) }
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { render(SupplyDrop.state, false); ticker.postDelayed(this, 30_000) } }
    private var lastPrimary: SupplyDropMachine.Action? = null

    init {
        orientation = VERTICAL
        clipChildren = false; clipToPadding = false

        // ---- hero card
        val hero = LinearLayout(context).apply {
            orientation = VERTICAL; background = SupplyDropGlass.card(context, tint = accents[1])
            setPadding(dpi(20f), dpi(20f), dpi(20f), dpi(20f))
        }
        val top = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(glyph, LayoutParams(dpi(60f), dpi(60f)))
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        col.addView(label); col.addView(title, LayoutParams(-1, -2).apply { topMargin = dpi(2f) })
        top.addView(col, LayoutParams(0, -2, 1f).apply { marginStart = dpi(14f) })
        hero.addView(top)
        hero.addView(status, LayoutParams(-1, -2).apply { topMargin = dpi(14f) })
        hero.addView(progress, LayoutParams(-1, dpi(8f)).apply { topMargin = dpi(12f) })
        notesBox.addView(notesTitle)
        notesBox.addView(notesList, LayoutParams(-1, -2).apply { topMargin = dpi(6f) })
        notesBox.background = SupplyDropGlass.card(context, radiusDp = 18f)
        notesBox.setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        hero.addView(notesBox, LayoutParams(-1, -2).apply { topMargin = dpi(14f) })
        hero.addView(button, LayoutParams(-1, dpi(50f)).apply { topMargin = dpi(16f) })
        button.setOnClickListener {
            val a = context as? Activity ?: return@setOnClickListener
            SupplyDrop.primary(a)
        }
        addView(hero, LayoutParams(-1, -2))
        checkRow = hero

        // ---- settings card
        val settings = LinearLayout(context).apply {
            orientation = VERTICAL; background = SupplyDropGlass.card(context)
            setPadding(dpi(18f), dpi(6f), dpi(18f), dpi(6f))
        }
        val auto = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(64f)
            setPadding(0, dpi(10f), 0, dpi(10f)); isClickable = true; isFocusable = true
            setOnClickListener { autoSwitch.performClick() }
        }
        val autoCol = LinearLayout(context).apply { orientation = VERTICAL }
        autoCol.addView(text(15.5f, SupplyDropGlass.WHITE).apply { text = SupplyDropText.AUTO_CHECK })
        autoCol.addView(text(12.5f, SupplyDropGlass.FAINT).apply { text = SupplyDropText.AUTO_CHECK_HELP },
            LayoutParams(-1, -2).apply { topMargin = dpi(2f) })
        auto.addView(autoCol, LayoutParams(0, -2, 1f))
        auto.addView(autoSwitch, LayoutParams(-2, -2).apply { marginStart = dpi(12f) })
        autoSwitch.set(SupplyDrop.autoCheck, false)
        autoSwitch.onChange = { SupplyDrop.autoCheck = it }
        settings.addView(auto)
        settings.addView(View(context).apply { setBackgroundColor(0x1FFFFFFF) }, LayoutParams(-1, dpi(1f)))
        settings.addView(checkedLine, LayoutParams(-1, -2).apply { topMargin = dpi(12f); bottomMargin = dpi(12f) })
        addView(settings, LayoutParams(-1, -2).apply { topMargin = dpi(14f) })
        autoRow = auto

        addView(text(12f, SupplyDropGlass.FAINT).apply { text = SupplyDropText.TRUST; gravity = Gravity.CENTER },
            LayoutParams(-1, -2).apply { topMargin = dpi(14f); marginStart = dpi(12f); marginEnd = dpi(12f) })

        render(SupplyDrop.state, animate = false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        SupplyDrop.addListener(listener)
        ticker.postDelayed(tick, 30_000)
    }

    override fun onDetachedFromWindow() {
        SupplyDrop.removeListener(listener)
        ticker.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    private fun render(s: SupplyDropState, animate: Boolean) {
        val app = cfg.appName
        title.text = SupplyDropText.current(app, SupplyDrop.installedVersionName)
        status.text = SupplyDropMachine.status(s, app, System.currentTimeMillis())
        status.setTextColor(if (s is SupplyDropState.Failed) 0xFFFFB4B4.toInt() else SupplyDropGlass.SOFT)
        glyph.falling = s is SupplyDropState.Checking || s is SupplyDropState.Downloading || s is SupplyDropState.Verifying || s is SupplyDropState.Installing
        glyph.landed = s is SupplyDropState.Ready || s is SupplyDropState.NeedsPermission
        when (s) {
            is SupplyDropState.Downloading -> { progress.visibility = VISIBLE; progress.fraction = s.fraction }
            is SupplyDropState.Verifying, is SupplyDropState.Installing, is SupplyDropState.Checking -> { progress.visibility = VISIBLE; progress.fraction = -1f }
            else -> { progress.visibility = GONE; progress.fraction = 0f }
        }
        val rel = s.releaseOrNull
        val showNotes = rel != null && rel.notes.isNotEmpty() && s !is SupplyDropState.UpToDate
        notesBox.visibility = if (showNotes) VISIBLE else GONE
        if (showNotes && rel != null) {
            notesTitle.text = "${SupplyDropText.NOTES} \u00b7 ${rel.versionName}"
            if (notesList.tag != rel.versionCode) {
                notesList.removeAllViews()
                for (n in rel.notes) notesList.addView(text(13.5f, SupplyDropGlass.SOFT).apply { text = "\u2022  $n" },
                    LayoutParams(-1, -2).apply { topMargin = dpi(3f) })
                notesList.tag = rel.versionCode
            }
        }
        val action = SupplyDropMachine.primary(s)
        button.text = SupplyDropMachine.label(s, action)
        val enabled = action != SupplyDropMachine.Action.NONE
        button.isEnabled = enabled
        if (action != lastPrimary) {
            button.background = SupplyDropGlass.pill(context, if (action == SupplyDropMachine.Action.CANCEL) intArrayOf(0x40FFFFFF, 0x30FFFFFF) else accents, enabled)
            button.setTextColor(if (enabled && action != SupplyDropMachine.Action.CANCEL) 0xFF10131F.toInt() else SupplyDropGlass.WHITE)
            if (animate && lastPrimary != null && SupplyDropGlass.animationsOn(context)) {
                button.scaleX = 0.96f; button.scaleY = 0.96f
                button.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
            }
            lastPrimary = action
        }
        val last = SupplyDrop.lastCheckedAt
        val ch = if (cfg.channel != SupplyDropManifest.DEFAULT_CHANNEL) " \u00b7 ${cfg.channel} channel" else ""
        checkedLine.text = (if (last > 0) SupplyDropText.lastChecked(SupplyDropText.ago(System.currentTimeMillis() - last)) else "Not checked yet") + ch
        contentDescription = "${SupplyDropText.NAME}. ${title.text}. ${status.text}"
    }

    private fun text(size: Float, color: Int, medium: Boolean = false) = TextView(context).apply {
        textSize = size; setTextColor(color)
        if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}

/**
 * The small "Incoming drop" card for a host's home screen. Hidden unless a drop is waiting (or downloading /
 * landed). [onTap] usually opens the host's updates screen (or [SupplyDropActivity.open]).
 */
class SupplyDropBanner(context: Context, private val onTap: () -> Unit) : LinearLayout(context) {
    private val cfg = SupplyDrop.config
    private fun dpi(v: Float) = SupplyDropGlass.dp(context, v).toInt()
    private val glyph = SupplyDropGlyphView(context, cfg.accentColors)
    private val head = TextView(context).apply {
        textSize = 11.5f; letterSpacing = 0.1f; setTextColor(SupplyDropGlass.withAlpha(cfg.accentColors[0], 0.95f))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val line = TextView(context).apply {
        textSize = 14f; setTextColor(SupplyDropGlass.WHITE); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
    }
    private val chip = TextView(context).apply {
        textSize = 13f; setTextColor(0xFF10131F.toInt()); gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cfg.accentColors).apply { cornerRadius = SupplyDropGlass.dp(context, 16f) }
        setPadding(dpi(14f), 0, dpi(14f), 0)
    }
    private val listener: (SupplyDropState) -> Unit = { render(it, true) }
    /** Called when the banner shows or hides (hosts can re-layout). */
    var onVisibilityChanged: ((Boolean) -> Unit)? = null

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = SupplyDropGlass.card(context, radiusDp = 22f, tint = cfg.accentColors[1], ripple = true)
        setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
        isClickable = true; isFocusable = true
        setOnClickListener { onTap() }
        addView(glyph, LayoutParams(dpi(40f), dpi(40f)))
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        col.addView(head); col.addView(line)
        addView(col, LayoutParams(0, -2, 1f).apply { marginStart = dpi(12f); marginEnd = dpi(10f) })
        addView(chip, LayoutParams(-2, dpi(32f)))
        visibility = GONE
        if (SupplyDrop.isInitialized) render(SupplyDrop.state, false)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); SupplyDrop.addListener(listener) }
    override fun onDetachedFromWindow() { SupplyDrop.removeListener(listener); super.onDetachedFromWindow() }

    private fun render(s: SupplyDropState, animate: Boolean) {
        val show = s.hasUpdate
        val rel = s.releaseOrNull
        if (show && rel != null) {
            when (s) {
                is SupplyDropState.Downloading -> {
                    head.text = SupplyDropText.DOWNLOADING.uppercase()
                    line.text = "${cfg.appName} ${rel.versionName}" + (if (s.fraction >= 0) " \u00b7 ${(s.fraction * 100).toInt()}%" else "")
                    chip.text = "Open"
                }
                is SupplyDropState.Ready, is SupplyDropState.NeedsPermission, is SupplyDropState.Installing -> {
                    head.text = SupplyDropText.LANDED.uppercase()
                    line.text = "${cfg.appName} ${rel.versionName} is ready to install"
                    chip.text = "Install"
                }
                else -> {
                    head.text = SupplyDropText.INCOMING.uppercase()
                    line.text = SupplyDropText.bannerLine(cfg.appName, rel.versionName)
                    chip.text = "Update"
                }
            }
            glyph.falling = s is SupplyDropState.Downloading
            glyph.landed = s is SupplyDropState.Ready
            contentDescription = "${head.text}. ${line.text}. ${chip.text}"
        }
        val was = visibility == VISIBLE
        if (show == was) return
        if (show) {
            visibility = VISIBLE
            if (animate && SupplyDropGlass.animationsOn(context)) {
                alpha = 0f; translationY = -SupplyDropGlass.dp(context, 10f)
                animate().alpha(1f).translationY(0f).setDuration(320).setInterpolator(DecelerateInterpolator()).start()
            }
        } else visibility = GONE
        onVisibilityChanged?.invoke(show)
    }
}

/**
 * A ready-made full screen for hosts that don't embed [SupplyDropPanel] in their own settings: dark backdrop with
 * soft accent glows, a back button, the title and the panel.
 */
class SupplyDropActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!SupplyDrop.isInitialized) { finish(); return }
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = 0xFF0B0D1A.toInt(); window.navigationBarColor = 0xFF0B0D1A.toInt()
        val acc = SupplyDrop.config.accentColors
        fun dpi(v: Float) = SupplyDropGlass.dp(this, v).toInt()
        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                0xFF0B0D1A.toInt(), blend(acc[1], 0xFF0B0D1A.toInt(), 0.82f), blend(acc[0], 0xFF0B0D1A.toInt(), 0.88f)))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dpi(16f), dpi(8f), dpi(16f), dpi(40f)); clipChildren = false
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(TextView(this).apply {
            text = "\u2039"; textSize = 30f; setTextColor(SupplyDropGlass.WHITE); gravity = Gravity.CENTER
            background = SupplyDropGlass.card(this@SupplyDropActivity, radiusDp = 22f, ripple = true)
            contentDescription = "Back"; isClickable = true; setOnClickListener { finish() }
            setPadding(0, 0, 0, dpi(4f))
        }, LinearLayout.LayoutParams(dpi(44f), dpi(44f)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(TextView(this).apply { text = SupplyDropText.TITLE; textSize = 24f; setTextColor(SupplyDropGlass.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        tcol.addView(TextView(this).apply { text = SupplyDropText.SUBTITLE; textSize = 13f; setTextColor(SupplyDropGlass.SOFT) })
        bar.addView(tcol, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dpi(14f) })
        col.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(8f); bottomMargin = dpi(20f) })
        col.addView(SupplyDropPanel(this), LinearLayout.LayoutParams(-1, -2))
        root.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(col) },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.fitsSystemWindows = true
        setContentView(root)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, s: Int) = (x shr s) and 0xFF
        fun mix(s: Int) = (ch(a, s) * (1 - t) + ch(b, s) * t).toInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    companion object {
        fun open(ctx: Context) = ctx.startActivity(Intent(ctx, SupplyDropActivity::class.java)
            .apply { if (ctx !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    }
}
