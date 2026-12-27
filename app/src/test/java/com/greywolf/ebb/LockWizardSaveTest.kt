package com.greywolf.ebb

import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.and
import com.greywolf.ebb.core.*
import com.greywolf.ebb.ui.screens.LockWizard
import com.greywolf.ebb.ui.theme.EbbTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Let me skip a break" set in the lock wizard reaches the saved rule: new lock, edit, and queued (take-effect-tomorrow) edit. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w411dp-h780dp-xxhdpi")
class LockWizardSaveTest {
    @get:Rule val rule = createComposeRule()

    private fun host(initial: LockRule, isEdit: Boolean, onSave: (LockRule) -> Unit) {
        rule.setContent {
            EbbTheme(reduceMotion = true) {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    LockWizard("YouTube", initial, isEdit, null, { null }, {}, onSave, null)
                }
            }
        }
        rule.waitForIdle()
    }

    private val skipToggle = isToggleable() and hasText("Let me skip a break")

    @Test fun newBreather_skipOn_savesBreakSkippable() {
        var saved: LockRule? = null
        host(LockRule(pkg = "com.google.android.youtube"), isEdit = false) { saved = it }
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()          // style -> breather
        rule.onNode(skipToggle).assertIsOff().performClick(); rule.waitForIdle()
        rule.onNode(skipToggle).assertIsOn()
        rule.onNodeWithText("You can skip a break").assertExists()
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()          // -> when
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()          // -> review
        rule.onNodeWithText("Allowed").assertExists()
        rule.onNodeWithText("Turn on lock").performClick(); rule.waitForIdle()
        val r = requireNotNull(saved)
        assertEquals(LockStyle.BREATHER, r.style)
        assertTrue("breakSkippable lost on create", r.breakSkippable)
        // ...and the stored row (new lock) keeps it.
        assertTrue(RuleEdits.save(null, r, 1000, 2000).row.breakSkippable)
    }

    @Test fun editBreather_turnSkipOn_savesIt() {
        var saved: LockRule? = null
        val stored = LockRule(id = 5, pkg = "com.google.android.youtube", breakSkippable = false, createdAt = 10)
        host(stored, isEdit = true) { saved = it }
        rule.onNodeWithText("Never").performClick(); rule.waitForIdle()         // review row "Skip a break" -> breather step
        rule.onNode(skipToggle).performClick(); rule.waitForIdle()
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Next").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Allowed").assertExists()
        rule.onNodeWithText("Save changes").performClick(); rule.waitForIdle()
        val r = requireNotNull(saved)
        assertEquals(5L, r.id)
        assertTrue("breakSkippable lost on edit", r.breakSkippable)
        val s = RuleEdits.save(stored, r, 1000, 2000)
        assertFalse(s.queued); assertTrue(s.row.breakSkippable); assertEquals(5L, s.row.id)
    }

    @Test fun queuedEdit_keepsBreakSkippable_whenApplied() {
        val stored = LockRule(id = 5, pkg = "yt", noEdit = true, breakSkippable = false, createdAt = 10)
        val s = RuleEdits.save(stored, stored.copy(breakSkippable = true), 1000, 2000)
        assertTrue(s.queued); assertTrue(s.row.breakSkippable); assertEquals("pending:5", s.row.origin); assertFalse(s.row.enabled)
        val applied = RuleEdits.applyPending(s.row.copy(id = 9), stored)
        assertEquals(5L, applied.id); assertTrue(applied.enabled); assertEquals("user", applied.origin)
        assertTrue("breakSkippable lost when the queued edit applied", applied.breakSkippable)
    }
}
