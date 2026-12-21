package com.greywolf.ebb

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.FocusPreset
import com.greywolf.ebb.data.FocusState
import com.greywolf.ebb.data.Schedule
import com.greywolf.ebb.ui.*
import com.greywolf.ebb.ui.screens.*
import com.greywolf.ebb.ui.theme.Ebb
import com.greywolf.ebb.ui.theme.EbbTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders key screens with demo data (the same numbers as the mockups) to PNGs under app/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private val M = 60_000L

    /** 1.1.1: set to 1.3 by the *_fs13 tests (OnePlus users often run 1.1–1.3x text). */
    private var fontScale = 1.0f

    private fun shot(name: String, content: @Composable () -> Unit) {
        val fs = fontScale
        rule.setContent {
            EbbTheme(reduceMotion = true) {
                val d = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fs)) {
                    Box(Modifier.fillMaxSize().background(Ebb.Bg)) { content() }
                }
            }
        }
        rule.mainClock.advanceTimeBy(2000)
        rule.onRoot().captureRoboImage("build/screenshots/${if (fs != 1.0f) "${name}_fs$fs" else name}.png")
    }

    private val insights = listOf(
        Insight("long:yt", InsightType.LONG_SESSIONS, "Long sessions", "YouTube sessions are running 38 min on average.", "A gentle nudge partway through makes it easier to stop on your own terms.", "Nudge me at 20 min", InsightAction.Nudge("com.google.android.youtube", 20), 10.0),
        Insight("late", InsightType.LATE_NIGHT, "Late nights", "52 min a night after 11 pm", "Mostly YouTube and Discord. Winding down earlier helps tomorrow start better.", "Wind down at 10:30", InsightAction.WindDown(1350, 420), 9.0),
        Insight("quick:dc", InsightType.QUICK_CHECKS, "Pickups", "You check Discord 31 times a day", "Most checks last under a minute and follow a notification.", "Bundle notifications", InsightAction.Bundle("com.discord"), 8.0),
        Insight("win:school", InsightType.WINS, "Win", "School apps up 18 min a day", "VEXcode is leading the way. Nice work.", null, InsightAction.None, 4.0),
    )

    private val today = TodayUi(
        "Saturday, Dec 19", 192 * M, 220 * M,
        listOf(CatSlice(Category.VIDEO, 84 * M), CatSlice(Category.SOCIAL, 58 * M), CatSlice(Category.SCHOOL, 31 * M), CatSlice(Category.MUSIC, 19 * M)),
        46, "7:12", 112, true,
        listOf(
            AppUsageUi("com.google.android.youtube", "YouTube", Category.VIDEO, 84 * M, 14, 9),
            AppUsageUi("com.discord", "Discord", Category.SOCIAL, 46 * M, 31, 61),
            AppUsageUi("com.vex.vexcode", "VEXcode", Category.SCHOOL, 31 * M, 4, 0),
            AppUsageUi("com.spotify.music", "Spotify", Category.MUSIC, 19 * M, 3, 2),
        ), false,
    )

    @Test fun today() = shot("01_today") {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { TodayScreen(today, insights.filter { it.type != InsightType.WINS }, "D", {}, {}, {}, {}, {}) }
            BottomNav(0) {}
        }
    }

    @Test fun trends() = shot("02_trends") {
        val heat = (0 until 7).map { r -> FloatArray(12) { c -> (listOf(0f, 0f, 0f, .1f, .25f, .3f, .4f, .35f, .45f, .6f, .95f, .7f)[c] * (0.7f + 0.05f * r)).coerceAtMost(1f) } }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                TrendsScreen(TrendsUi(Period.WEEK, "Dec 13 – 19", 196 * M, 12,
                    listOf("M" to 170 * M, "T" to 120 * M, "W" to 225 * M, "T" to 130 * M, "F" to 205 * M, "S" to 245 * M, "S" to 192 * M), 6,
                    listOf(CatSlice(Category.VIDEO, 74 * M), CatSlice(Category.SOCIAL, 47 * M), CatSlice(Category.SCHOOL, 31 * M), CatSlice(Category.MUSIC, 20 * M), CatSlice(Category.OTHER, 24 * M)),
                    heat, "9–10 pm")) {}
            }
            BottomNav(1) {}
        }
    }

    @Test fun insights() = shot("03_insights") {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { InsightsScreen(InsightsUi(BalanceScore(72, 6, "Up 6 from last week. Chrome down 22%."), insights.drop(1), true), {}, {}, {}) }
            BottomNav(2) {}
        }
    }

    @Test fun limits() = shot("04_limits") {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                LimitsScreen(LimitsUi(FocusPreset(1, "Focus session", 45), emptyList(), 45, 6,
                    listOf(
                        TimerUi("com.google.android.youtube", "YouTube", 84 * M, 90, LockStyle.PAUSE, 1, true),
                        TimerUi("com.discord", "Discord", 46 * M, 60, LockStyle.PAUSE, 2, true),
                        TimerUi("com.instagram.android", "Instagram", 12 * M, 30, LockStyle.HARD, 3, true),
                    ), emptyList(),
                    listOf(Schedule(1, "Wind down", Days.ALL, 1350, 420, true, "VIDEO,SOCIAL"), Schedule(2, "Robotics", 0b0001010, 900, 1020, false, "", icon = "gear")),
                    FocusState(), true), {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {})
            }
            BottomNav(3) {}
        }
    }

    @Test fun appDetail() = shot("05_app_detail") {
        AppDetailScreen(AppDetailUi("com.google.android.youtube", "YouTube", Category.VIDEO, 84 * M, 19,
            listOf("M" to 60 * M, "T" to 42 * M, "W" to 88 * M, "T" to 38 * M, "F" to 70 * M, "S" to 104 * M, "S" to 84 * M),
            38 * M, 62 * M, 14, 14, true, 60, true, 20, false, emptyList()), {}, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {})
    }

    @Test fun lockWizard() = shot("06_lock_wizard") {
        LockWizard("YouTube", LockRule(pkg = "com.google.android.youtube"), false, null, { null }, {}, {}, null)
    }

    @Test fun lockReview() = shot("07_lock_review") {
        LockWizard("YouTube", LockRule(id = 5, pkg = "com.google.android.youtube", whenMode = WhenMode.SCHEDULE, days = Days.WEEKDAYS, fromMin = 900, untilMin = 1350),
            true, null, { "Based on your usage, this would have cut about **25 min a day** last week." }, {}, {}, null)
    }

    @Test fun breather() = shot("08_breather") {
        BreatherLock("com.google.android.youtube", "YouTube", Decision.Break(1, 31_000, 45, false, BreakVisual.BREATHING, 3, 20), 0, 84 * M, {}, {})
    }

    @Test fun paused() = shot("09_pause") {
        PauseLock("com.discord", "Discord", Decision.Paused(2, 60, 2, 3, 1, 0, ""), 0, "midnight", {}, {})
    }

    @Test fun hardLock() = shot("10_hard_lock") {
        HardLock("com.instagram.android", "Instagram", Decision.Locked(3, java.time.LocalDate.now().plusDays(1).atTime(7, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), Emergency.NONE, 0, true, java.time.LocalDate.of(2026, 12, 19).atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), "limit"), 0, {}, {})
    }

    @Test fun focus() = shot("11_focus") {
        FocusSessionScreen(FocusState(true, 0, 45 * M, "Autonomous code, block 2", canEnd = true),
            listOf(FocusAppUi("com.google.android.youtube", "YouTube"), FocusAppUi("com.discord", "Discord"), FocusAppUi("com.instagram.android", "Instagram"), FocusAppUi("com.snapchat.android", "Snapchat")),
            (45 * M) - (17 * M + 4_000), {}, {}, {})
    }

    @Test fun settings() = shot("12_settings") {
        SettingsScreen(com.greywolf.ebb.data.Settings(onboarded = true, displayName = "Daniel"), PermState(usage = true, notifications = true, overlay = true, accessibility = false), {}, {}, {}, {}, {}, {}, {}, {})
    }

    // 1.1: Settings > Updates (Supply Drop panel, a classic View inside Compose). Idle state: no network in tests.
    @Test fun updates() = shot("13_updates") { UpdatesScreen {} }

    // ---- 1.1.1: large-text audit (fontScale 1.3) of every screen; files end in _fs1.3 ----
    @Test fun today_fs13() { fontScale = 1.3f; today() }
    @Test fun trends_fs13() { fontScale = 1.3f; trends() }
    @Test fun insights_fs13() { fontScale = 1.3f; insights() }
    @Test fun limits_fs13() { fontScale = 1.3f; limits() }
    @Test fun appDetail_fs13() { fontScale = 1.3f; appDetail() }
    @Test fun lockWizard_fs13() { fontScale = 1.3f; lockWizard() }
    @Test fun lockReview_fs13() { fontScale = 1.3f; lockReview() }
    @Test fun breather_fs13() { fontScale = 1.3f; breather() }
    @Test fun paused_fs13() { fontScale = 1.3f; paused() }
    @Test fun hardLock_fs13() { fontScale = 1.3f; hardLock() }
    @Test fun focus_fs13() { fontScale = 1.3f; focus() }
    @Test fun settings_fs13() { fontScale = 1.3f; settings() }
    @Test fun updates_fs13() { fontScale = 1.3f; updates() }
}
