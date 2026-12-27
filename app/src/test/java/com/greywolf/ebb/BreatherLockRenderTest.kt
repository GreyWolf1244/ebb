package com.greywolf.ebb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.greywolf.ebb.core.*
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
 * 1.1.2 bug (Daniel, OnePlus 6T): a Breather lock with "Let me skip a break" on never showed "Skip this break".
 * The lock screen was a centered, non-scrolling column; the skip link was its last child, so on a ~780dp-tall screen
 * (less with bigger display size / font) it was pushed off the bottom. These renders check that the skip button and
 * "Go home" sit fully inside the screen at Daniel's size and a short phone, at normal and 1.3x text.
 */
abstract class BreatherLockChecks(private val capture: Boolean) {
    @get:Rule val rule = createComposeRule()
    private val M = 60_000L

    private fun render(name: String, fontScale: Float, visual: BreakVisual = BreakVisual.BREATHING, skippable: Boolean = true, onSkip: () -> Unit = {}) {
        val d = Decision.Break(1, 31_000, 45, skippable, visual, 3, 20)
        rule.setContent {
            EbbTheme(reduceMotion = true) {
                val dens = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(dens.density, fontScale), LocalInspectionMode provides true) {
                    Box(Modifier.fillMaxSize().background(Ebb.Bg)) {
                        BreatherLock("com.google.android.youtube", "YouTube", d, 0, 84 * M, {}, onSkip)
                    }
                }
            }
        }
        rule.waitForIdle()
        if (capture) rule.onRoot().captureRoboImage("build/screenshots/$name.png")
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val home = rule.onNodeWithText("Go home").fetchSemanticsNode().boundsInRoot
        assertTrue("Go home off-screen in $name: $home vs $root", home.top >= root.top && home.bottom <= root.bottom && home.height > 0)
        if (skippable) {
            val node = rule.onNodeWithText("Skip this break")
            node.assertHasClickAction()
            val b = node.fetchSemanticsNode().boundsInRoot
            assertTrue("Skip this break off-screen in $name: $b vs $root", b.top >= root.top && b.bottom <= root.bottom && b.height > 0)
            assertTrue("Skip button too small to tap in $name: $b", b.height >= 40f * rule.density.density - 1)
        } else {
            assertTrue("skip shown for an unskippable break", rule.onAllNodesWithTextCount("Skip this break") == 0)
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(t: String) =
        onAllNodes(androidx.compose.ui.test.hasText(t)).fetchSemanticsNodes().size

    // Daniel's OnePlus 6T: 1080x2340, ~411x780dp usable.
    @Test @Config(sdk = [34], qualifiers = "w411dp-h780dp-xxhdpi") fun breather411x780_fs1_0() = render("30_breather_411x780_fs1.0", 1.0f)
    @Test @Config(sdk = [34], qualifiers = "w411dp-h780dp-xxhdpi") fun breather411x780_fs1_3() = render("31_breather_411x780_fs1.3", 1.3f)
    // Short phone (or a big display-size setting).
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi") fun breather360x640_fs1_0() = render("32_breather_360x640_fs1.0", 1.0f)
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi") fun breather360x640_fs1_3() = render("33_breather_360x640_fs1.3", 1.3f)
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi") fun breatherUsage360x640_fs1_3() = render("34_breather_usage_360x640_fs1.3", 1.3f, BreakVisual.USAGE)
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi") fun breatherCountdownNotSkippable() = render("35_breather_countdown_noskip_360x640", 1.0f, BreakVisual.COUNTDOWN, skippable = false)

    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi") fun skipTapCallsOnSkip() {
        var skipped = 0
        render("36_breather_skip_tap", 1.3f, onSkip = { skipped++ })
        rule.onNodeWithText("Skip this break").performClick()
        assertTrue("onSkip not called", skipped == 1)
    }
}

/** Screenshots (CI, x86: Robolectric native graphics). PNGs land in build/screenshots and the ci-out branch. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class BreatherLockRenderTest : BreatherLockChecks(capture = true)

/** Same bounds checks without pixels: runs anywhere (also the aarch64 sandbox, where native graphics can't load). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class BreatherLockBoundsTest : BreatherLockChecks(capture = false)
