package com.greywolf.ebb.service

import android.content.Context
import com.greywolf.ebb.core.Decision
import com.greywolf.ebb.core.RuleState
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File

/** What the lock screen is showing right now (same process as the enforcer). */
data class LockRequest(val pkg: String, val label: String, val decision: Decision, val usageTodayMs: Long, val scheduleName: String? = null)

object LockBus {
    val current = MutableStateFlow<LockRequest?>(null)
    /** Package the lock screen is covering, while it is visible. */
    @Volatile var coveringPkg: String? = null
    /** Bumped whenever a button on the lock screen changes rule state, so the enforcer re-evaluates immediately. */
    val kick = MutableStateFlow(0L)
    /** Latest foreground package reported by the accessibility service (and when). */
    @Volatile var a11yPkg: String? = null
    @Volatile var a11yAt: Long = 0
    @Volatile var a11yConnected: Boolean = false
    /** Schedule id → emergency bypass until (epoch ms). */
    val scheduleBypass = java.util.concurrent.ConcurrentHashMap<Long, Long>()
}

/** Per-rule runtime state, persisted so it survives restarts and reboots. */
object RuleStates {
    private val map = HashMap<Long, RuleState>()
    private var file: File? = null
    private var dirty = false

    @Synchronized fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.filesDir, "rule_states.json")
        runCatching {
            val o = JSONObject(file!!.readText())
            o.keys().forEach { k ->
                val j = o.getJSONObject(k)
                map[k.toLong()] = RuleState(
                    day = j.optInt("day", -1), sessionMs = j.optLong("sessionMs"), lastFgAt = j.optLong("lastFgAt"),
                    breakEndsAt = j.optLong("breakEndsAt"), breaksTaken = j.optInt("breaksTaken"), extrasUsed = j.optInt("extrasUsed"),
                    extraMsLeft = j.optLong("extraMsLeft"), extraWaitEndsAt = j.optLong("extraWaitEndsAt"), carried = j.optInt("carried"),
                    hardLockedUntil = j.optLong("hardLockedUntil"), hardTriggeredDay = j.optInt("hardTriggeredDay", -1), emergencyUntil = j.optLong("emergencyUntil"),
                )
            }
        }
    }

    @Synchronized fun get(id: Long): RuleState = map[id] ?: RuleState()
    @Synchronized fun put(id: Long, s: RuleState) { if (map[id] != s) { map[id] = s; dirty = true } }
    /**
     * Read-modify-write under the lock. The enforcer's tick and the lock screen's buttons both change a rule's state;
     * a plain get/put pair let a tick that read the state just before "Skip this break" write the old break back.
     */
    @Synchronized fun <T> update(id: Long, f: (RuleState) -> Pair<RuleState, T>): T {
        val (ns, out) = f(get(id)); put(id, ns); return out
    }
    @Synchronized fun remove(id: Long) { map.remove(id); dirty = true }

    @Synchronized fun flush(force: Boolean = false) {
        if (!dirty && !force) return
        val f = file ?: return
        val o = JSONObject()
        map.forEach { (k, s) ->
            o.put(k.toString(), JSONObject().put("day", s.day).put("sessionMs", s.sessionMs).put("lastFgAt", s.lastFgAt)
                .put("breakEndsAt", s.breakEndsAt).put("breaksTaken", s.breaksTaken).put("extrasUsed", s.extrasUsed)
                .put("extraMsLeft", s.extraMsLeft).put("extraWaitEndsAt", s.extraWaitEndsAt).put("carried", s.carried)
                .put("hardLockedUntil", s.hardLockedUntil).put("hardTriggeredDay", s.hardTriggeredDay).put("emergencyUntil", s.emergencyUntil))
        }
        runCatching { val tmp = File(f.path + ".tmp"); tmp.writeText(o.toString()); tmp.renameTo(f) }
        dirty = false
    }
}
