package com.greywolf.ebb

import com.greywolf.ebb.core.*
import org.junit.Assert.*
import org.junit.Test

class InsightsEngineTest {
    private val MIN = 60_000L
    private fun week(pkg: String, label: String, cat: Category, perDayMin: Long, sessions: Int = 3, late: Long = 0, quick: Int = 0, quickNotif: Int = 0, startDay: Int = 0) =
        (0 until 7).map { AppDay(pkg, label, cat, startDay + it, perDayMin * MIN, sessions, perDayMin * MIN / maxOf(1, sessions), late * MIN, quick, quickNotif) }

    @Test fun longSessions_suggestsNudgeAtRoughlyHalf() {
        val w = week("yt", "YouTube", Category.VIDEO, 76, sessions = 2) // 38 min avg
        val out = InsightsEngine.generate(w, emptyList(), InsightConfig(), ExistingSetup())
        val i = out.first { it.type == InsightType.LONG_SESSIONS }
        assertEquals("YouTube sessions are running 38 min on average.", i.title)
        assertEquals(InsightAction.Nudge("yt", 20), i.action)
        assertEquals("Nudge me at 20 min", i.actionLabel)
    }

    @Test fun longSessions_skippedWhenNudgeExistsOrSchoolApp() {
        val w = week("yt", "YouTube", Category.VIDEO, 76, sessions = 2)
        assertTrue(InsightsEngine.generate(w, emptyList(), InsightConfig(), ExistingSetup(nudgePkgs = setOf("yt"))).none { it.type == InsightType.LONG_SESSIONS })
        val school = week("vex", "VEXcode", Category.SCHOOL, 120, sessions = 2)
        assertTrue(InsightsEngine.generate(school, emptyList(), InsightConfig(), ExistingSetup()).none { it.type == InsightType.LONG_SESSIONS })
    }

    @Test fun lateNight_suggestsWindDown() {
        val w = week("yt", "YouTube", Category.VIDEO, 60, late = 30) + week("dc", "Discord", Category.SOCIAL, 40, late = 22)
        val i = InsightsEngine.generate(w, emptyList(), InsightConfig(), ExistingSetup()).first { it.type == InsightType.LATE_NIGHT }
        assertEquals("52 min a night after 11 pm", i.title)
        assertTrue(i.body.startsWith("Mostly YouTube and Discord"))
        assertEquals(InsightAction.WindDown(22 * 60 + 30, 7 * 60), i.action)
        assertTrue(InsightsEngine.generate(w, emptyList(), InsightConfig(), ExistingSetup(hasWindDown = true)).none { it.type == InsightType.LATE_NIGHT })
    }

    @Test fun quickChecks_afterNotifications_suggestBundle() {
        val w = week("dc", "Discord", Category.SOCIAL, 46, sessions = 31, quick = 31, quickNotif = 20)
        val i = InsightsEngine.generate(w, emptyList(), InsightConfig(), ExistingSetup()).first { it.type == InsightType.QUICK_CHECKS }
        assertEquals("You check Discord 31 times a day", i.title)
        assertEquals(InsightAction.Bundle("dc"), i.action)
    }

    @Test fun spike_suggestsLimitNearLastWeek() {
        val last = week("ig", "Instagram", Category.SOCIAL, 30, startDay = -7)
        val now = week("ig", "Instagram", Category.SOCIAL, 60)
        val i = InsightsEngine.generate(now, last, InsightConfig(), ExistingSetup()).first { it.type == InsightType.SPIKES }
        assertEquals("Instagram is up 100% this week", i.title)
        assertEquals(InsightAction.Limit("ig", 30), i.action)
    }

    @Test fun wins_forDecreaseAndSchoolIncrease() {
        val last = week("yt", "YouTube", Category.VIDEO, 100, startDay = -7) + week("vex", "VEXcode", Category.SCHOOL, 10, startDay = -7)
        val now = week("yt", "YouTube", Category.VIDEO, 60) + week("vex", "VEXcode", Category.SCHOOL, 28)
        val out = InsightsEngine.generate(now, last, InsightConfig(), ExistingSetup())
        assertTrue(out.any { it.key == "win:total" })
        val school = out.first { it.key == "win:school" }
        assertEquals("School apps up 18 min a day", school.title)
    }

    @Test fun respectsTypesDismissedAndMaxCards() {
        val w = week("yt", "YouTube", Category.VIDEO, 76, sessions = 2, late = 40) + week("dc", "Discord", Category.SOCIAL, 46, sessions = 31, quick = 31, quickNotif = 20)
        val all = InsightsEngine.generate(w, emptyList(), InsightConfig(), ExistingSetup())
        assertEquals(3, all.size)
        val one = InsightsEngine.generate(w, emptyList(), InsightConfig(maxCards = 1), ExistingSetup())
        assertEquals(1, one.size)
        val noLate = InsightsEngine.generate(w, emptyList(), InsightConfig(types = InsightType.entries.toSet() - InsightType.LATE_NIGHT), ExistingSetup(dismissed = setOf("quick:dc")))
        assertTrue(noLate.none { it.type == InsightType.LATE_NIGHT || it.key == "quick:dc" })
    }

    @Test fun strictnessChangesThresholds() {
        val w = week("yt", "YouTube", Category.VIDEO, 34, sessions = 2) // 17 min sessions
        assertTrue(InsightsEngine.generate(w, emptyList(), InsightConfig(strictness = Strictness.BALANCED), ExistingSetup()).none { it.type == InsightType.LONG_SESSIONS })
        assertTrue(InsightsEngine.generate(w, emptyList(), InsightConfig(strictness = Strictness.STRICT), ExistingSetup()).any { it.type == InsightType.LONG_SESSIONS })
    }

    @Test fun balanceScoreIsBoundedAndRewardsLessDistraction() {
        val heavy = week("yt", "YouTube", Category.VIDEO, 300, sessions = 3, late = 90)
        val light = week("yt", "YouTube", Category.VIDEO, 40, sessions = 3)
        val h = InsightsEngine.score(heavy, 120); val l = InsightsEngine.score(light, 30)
        assertTrue(h in 0..100 && l in 0..100)
        assertTrue(l > h)
        assertEquals(100, InsightsEngine.score(emptyList(), 0))
    }
}
