package com.greywolf.ebb

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.greywolf.ebb.core.Decision
import com.greywolf.ebb.core.Fmt
import com.greywolf.ebb.core.LockEngine
import com.greywolf.ebb.data.EbbDb
import com.greywolf.ebb.data.Prefs
import com.greywolf.ebb.service.EbbAccessibilityService
import com.greywolf.ebb.service.LockBus
import com.greywolf.ebb.service.RuleStates
import com.greywolf.ebb.ui.Deeplink
import com.greywolf.ebb.ui.screens.*
import com.greywolf.ebb.ui.theme.Ebb
import com.greywolf.ebb.ui.theme.EbbTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Full-screen lock shown over a paused app. "Go home" leaves; when the lock lifts it hands you back to the app. */
class LockActivity : ComponentActivity() {
    private var pkg: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0x00000000), SystemBarStyle.dark(0x00000000))
        super.onCreate(savedInstanceState)
        RuleStates.init(this)
        pkg = intent.getStringExtra("pkg")
        LockBus.coveringPkg = pkg
        setContent {
            EbbTheme {
                val req by LockBus.current.collectAsState()
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
                BackHandler { goHome() }
                val r = req?.takeIf { it.pkg == pkg }
                LaunchedEffect(r?.decision) { if (r != null && r.decision == Decision.Allow) backToApp() }
                Box(Modifier.fillMaxSize().background(Ebb.Bg)) {
                    if (r != null) AnimatedContent(r.decision::class, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith fadeOut() }, label = "lock") { _ ->
                        when (val d = r.decision) {
                            is Decision.Break -> BreatherLock(r.pkg, r.label, d, now, r.usageTodayMs, ::goHome) { skipBreak(r.pkg) }
                            is Decision.Paused -> PauseLock(r.pkg, r.label, d, now, resetLabel(), { act(d.ruleId) { rule, st -> LockEngine.requestExtra(rule, st, System.currentTimeMillis()) ?: st } }, ::goHome)
                            is Decision.Locked -> HardLock(r.pkg, r.label, d, now, ::goHome, { emergency(d) }, r.scheduleName)
                            is Decision.Focus -> FocusLock(r.pkg, r.label, d, now, ::goHome) { Deeplink.route.value = "focus"; startActivity(Intent(this@LockActivity, MainActivity::class.java).putExtra("route", "focus").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }
                            else -> {}
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pkg = intent.getStringExtra("pkg") ?: pkg
        LockBus.coveringPkg = pkg
    }

    private fun resetLabel(): String {
        val h = Prefs.get(this).settings.value.dayStartHour
        return if (h == 0) "midnight" else Fmt.clock(h * 60)
    }

    private fun act(ruleId: Long, f: (com.greywolf.ebb.core.LockRule, com.greywolf.ebb.core.RuleState) -> com.greywolf.ebb.core.RuleState) {
        lifecycleScope.launch {
            val rule = EbbDb.get(this@LockActivity).control().rule(ruleId) ?: return@launch
            RuleStates.update(ruleId) { st -> f(rule, st) to Unit }
            RuleStates.flush(force = true)
            LockBus.kick.value = System.nanoTime()
        }
    }

    /** "Skip this break": ends every skippable Breather break running on this app (stacked rules), then hands the app back. */
    private fun skipBreak(target: String) {
        lifecycleScope.launch {
            val now = System.currentTimeMillis()
            EbbDb.get(this@LockActivity).control().rules()
                .filter { it.pkg == target && !it.origin.startsWith("pending") }
                .forEach { rule -> RuleStates.update(rule.id) { st -> LockEngine.skipBreak(rule, st, now) to Unit } }
            RuleStates.flush(force = true)
            LockBus.kick.value = System.nanoTime()
        }
    }

    private fun emergency(d: Decision.Locked) {
        if (d.ruleId < 0) {
            LockBus.scheduleBypass[-d.ruleId] = System.currentTimeMillis() + 15 * 60_000L
            LockBus.kick.value = System.nanoTime()
        } else act(d.ruleId) { rule, st -> LockEngine.emergencyExit(rule, st, System.currentTimeMillis()) }
    }

    private fun goHome() {
        LockBus.coveringPkg = null
        val a11y = EbbAccessibilityService.instance
        if (a11y == null || !a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    private fun backToApp() {
        val p = pkg
        LockBus.coveringPkg = null
        LockBus.current.value = null
        p?.let { packageManager.getLaunchIntentForPackage(it) }?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        finish()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing) { if (LockBus.coveringPkg == pkg) LockBus.coveringPkg = null; finish() }
    }

    override fun onDestroy() {
        if (LockBus.coveringPkg == pkg && isFinishing) LockBus.coveringPkg = null
        super.onDestroy()
    }
}
