package com.greywolf.ebb

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.FocusPreset
import com.greywolf.ebb.data.FocusState
import com.greywolf.ebb.data.Schedule
import com.greywolf.ebb.ui.*
import com.greywolf.ebb.ui.components.LocalNavAnimScope
import com.greywolf.ebb.ui.components.appSharedKey
import com.greywolf.ebb.ui.components.LocalSharedScope
import com.greywolf.ebb.ui.screens.*
import com.greywolf.ebb.ui.theme.Ebb
import com.greywolf.ebb.ui.theme.EbbTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Limits screen rendered the way the app really hosts it: inside SharedTransitionLayout + AnimatedContent with motion ON,
 * so shared-element keys are live. The 1.1.0 bug (a lock on the same app as a timer drew as a blank card, its content
 * painted over the timer row) only shows in this setup; the plain screenshot tests never had a shared scope.
 * Each card's pixels are checked for drawn content, so a blank card fails the test.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-xhdpi")
class LimitsRenderTest {
    @get:Rule val rule = createComposeRule()
    private val M = 60_000L
    private val tank = "com.tankaboom.game"
    private val yt = "com.google.android.youtube"

    /** Daniel's case: a timer and a lock on the same app (Tank-a-Boom), plus a second lock, plus a schedule. */
    private val ui = LimitsUi(
        FocusPreset(1, "Focus session", 45), emptyList(), 45, 13,
        timers = listOf(TimerUi(tank, "Tank-a-Boom", 77 * M, 90, LockStyle.PAUSE, 1, true)),
        otherLocks = listOf(
            TimerUi(tank, "Tank-a-Boom", 77 * M, 60, LockStyle.BREATHER, 2, true),
            TimerUi(yt, "YouTube", 40 * M, 60, LockStyle.HARD, 3, true, WhenMode.SCHEDULE, Days.WEEKDAYS, 900, 1350),
        ),
        schedules = listOf(Schedule(1, "Wind down", Days.ALL, 1350, 420, true, "VIDEO,SOCIAL")),
        focus = FocusState(), locksCanShow = true,
    )

    private fun limits(u: LimitsUi = ui, onApp: (String) -> Unit = {}) = @Composable {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                LimitsScreen(u, {}, {}, {}, {}, {}, {}, onApp, {}, { _, _ -> }, {}, {}, {})
            }
            BottomNav(3) {}
        }
    }

    /** route 0 = Limits, route 1 = App detail for Tank-a-Boom opened from its timer row (shared bounds "timer:pkg"). */
    private fun host(fontScale: Float, reduceMotion: Boolean, route: State<Int>, u: LimitsUi = ui) {
        rule.setContent {
            EbbTheme(reduceMotion = reduceMotion) {
                val d = LocalDensity.current
                // Inspection mode only skips real app-icon loading (PackageManager on a worker thread trips Robolectric) and the
                // count-up / draw-in helpers; shared elements and AnimatedContent transitions stay live, as on a phone.
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale), LocalInspectionMode provides true) {
                    Box(Modifier.fillMaxSize().background(Ebb.Bg)) {
                        SharedTransitionLayout {
                            CompositionLocalProvider(LocalSharedScope provides this) {
                                AnimatedContent(route.value, transitionSpec = { fadeIn(tween(260, 60)) togetherWith fadeOut(tween(200)) }, label = "nav") { r ->
                                    CompositionLocalProvider(LocalNavAnimScope provides this) {
                                        if (r == 0) limits(u)()
                                        else AppDetailScreen(AppDetailUi(tank, "Tank-a-Boom", Category.GAMES, 77 * M), {}, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {},
                                            sharedKey = appSharedKey("timer", tank))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Captures the screen to [name].png, then checks every card's area in that same image: a card with content has bright
     * text pixels; the blank 1.1.0 card had none. Reads the PNG Roborazzi wrote, so it also works with a paused clock.
     */
    private fun captureAndCheck(name: String, tags: List<String> = listOf("timer-1", "lock-2", "lock-3", "schedule-1")) {
        val file = java.io.File("build/screenshots/$name.png")
        rule.onRoot().captureRoboImage(file.path)
        val img = requireNotNull(android.graphics.BitmapFactory.decodeFile(file.absolutePath)) { "no screenshot at $file (run via recordRoborazziDebug)" }
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val sx = img.width / root.width; val sy = img.height / root.height
        tags.forEach { tag ->
            val r = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            var bright = 0
            for (x in (r.left * sx).toInt().coerceAtLeast(0) until (r.right * sx).toInt().coerceAtMost(img.width))
                for (y in (r.top * sy).toInt().coerceAtLeast(0) until (r.bottom * sy).toInt().coerceAtMost(img.height)) {
                    val c = img.getPixel(x, y)
                    val l = 0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)
                    if (l > 140f) bright++
                }
            assertTrue("card '$tag' rendered blank in $name ($bright bright px in $r)", bright > 40)
        }
    }

    private fun settled(name: String, fontScale: Float) {
        val route = mutableStateOf(0)
        host(fontScale, reduceMotion = false, route = route)
        rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
        captureAndCheck(name)
    }

    @Test fun limitsSettled_1_0() = settled("20_limits_shared_fs1.0", 1.0f)
    @Test fun limitsSettled_1_3() = settled("21_limits_shared_fs1.3", 1.3f)

    /** Open App detail from the timer row, come back, let every transition finish: all cards must still draw. */
    @Test fun limitsAfterRoundTrip() {
        val route = mutableStateOf(0)
        host(1.0f, reduceMotion = false, route = route)
        rule.mainClock.advanceTimeBy(1500)
        route.value = 1; rule.mainClock.advanceTimeBy(3000)
        route.value = 0; rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
        captureAndCheck("22_limits_after_transition")
    }

    /** Animations disabled (reduce motion: shared elements and count-ups are off): the very first frame must be complete. */
    @Test fun limitsAnimationsDisabledFirstFrame() {
        rule.mainClock.autoAdvance = false
        host(1.0f, reduceMotion = true, route = mutableStateOf(0))
        rule.mainClock.advanceTimeByFrame()
        captureAndCheck("23_limits_no_anim_first_frame")
    }

    /** Motion on, first frame only (before any enter animation has run): cards still have their text. */
    @Test fun limitsMotionFirstFrame() {
        rule.mainClock.autoAdvance = false
        host(1.0f, reduceMotion = false, route = mutableStateOf(0))
        rule.mainClock.advanceTimeByFrame()
        captureAndCheck("24_limits_motion_first_frame")
    }

    /** Long app names + 1.3x text: names ellipsize, "used / limit" stays on one line and never overlaps. */
    @Test fun limitsLongNamesLargeText() {
        val u = ui.copy(
            timers = listOf(
                TimerUi(tank, "Tank-a-Boom: Battle Arena Ultimate Edition", 77 * M, 90, LockStyle.BREATHER, 1, true, WhenMode.OVER_LIMIT),
            ),
            otherLocks = ui.otherLocks.map { if (it.ruleId == 3L) it.copy(label = "YouTube Music & Podcasts Premium") else it },
            schedules = listOf(Schedule(1, "Wind down before robotics practice nights", Days.WEEKDAYS, 1350, 420, true, "VIDEO,SOCIAL")),
        )
        host(1.3f, reduceMotion = false, route = mutableStateOf(0), u = u)
        rule.mainClock.advanceTimeBy(3000)
        captureAndCheck("25_limits_long_names_fs1.3")
    }
}
