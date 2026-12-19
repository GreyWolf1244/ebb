package com.greywolf.ebb.data

import android.content.Context
import com.greywolf.ebb.core.InsightConfig
import com.greywolf.ebb.core.InsightType
import com.greywolf.ebb.core.Strictness
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class Settings(
    val onboarded: Boolean = false,
    val dayStartHour: Int = 0,
    /** UNLOCK or SCREEN_ON */
    val pickupMode: String = "UNLOCK",
    val countNotifications: Boolean = true,
    val customCategoryName: String = "Custom",
    val insightTypes: Set<InsightType> = InsightType.entries.toSet(),
    val maxInsights: Int = 3,
    val strictness: Strictness = Strictness.BALANCED,
    val quietEnabled: Boolean = true,
    val quietFrom: Int = 22 * 60,
    val quietUntil: Int = 7 * 60,
    /** OFF, DAILY, WEEKLY */
    val insightNotify: String = "WEEKLY",
    val enforcementOn: Boolean = true,
    val nudgesOn: Boolean = true,
    val selectedPresetId: Long = 0,
    val lastFocusMinutes: Int = 45,
    val trackingConfigured: Boolean = false,
    val displayName: String = "",
) {
    val insightConfig get() = InsightConfig(insightTypes, strictness, maxInsights)
}

data class FocusState(
    val active: Boolean = false,
    val startedAt: Long = 0,
    val endsAt: Long = 0,
    val label: String = "Focus",
    val mode: String = "SELECTED",
    val pausedPkgs: Set<String> = emptySet(),
    val allowedPkgs: Set<String> = emptySet(),
    val canEnd: Boolean = true,
) {
    val totalMs get() = endsAt - startedAt
}

/** Process-wide settings store (SharedPreferences + StateFlow). */
class Prefs private constructor(ctx: Context) {
    private val sp = ctx.getSharedPreferences("ebb", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings
    private val _focus = MutableStateFlow(loadFocus())
    val focus: StateFlow<FocusState> = _focus

    private fun load(): Settings = Settings(
        onboarded = sp.getBoolean("onboarded", false),
        dayStartHour = sp.getInt("dayStartHour", 0),
        pickupMode = sp.getString("pickupMode", "UNLOCK")!!,
        countNotifications = sp.getBoolean("countNotifications", true),
        customCategoryName = sp.getString("customCategoryName", "Custom")!!,
        insightTypes = sp.getStringSet("insightTypes", null)?.mapNotNull { n -> InsightType.entries.firstOrNull { it.name == n } }?.toSet()
            ?: InsightType.entries.toSet(),
        maxInsights = sp.getInt("maxInsights", 3),
        strictness = Strictness.entries.firstOrNull { it.name == sp.getString("strictness", null) } ?: Strictness.BALANCED,
        quietEnabled = sp.getBoolean("quietEnabled", true),
        quietFrom = sp.getInt("quietFrom", 22 * 60),
        quietUntil = sp.getInt("quietUntil", 7 * 60),
        insightNotify = sp.getString("insightNotify", "WEEKLY")!!,
        enforcementOn = sp.getBoolean("enforcementOn", true),
        nudgesOn = sp.getBoolean("nudgesOn", true),
        selectedPresetId = sp.getLong("selectedPresetId", 0),
        lastFocusMinutes = sp.getInt("lastFocusMinutes", 45),
        trackingConfigured = sp.getBoolean("trackingConfigured", false),
        displayName = sp.getString("displayName", "")!!,
    )

    fun update(f: (Settings) -> Settings) {
        val n = f(_settings.value)
        sp.edit()
            .putBoolean("onboarded", n.onboarded)
            .putInt("dayStartHour", n.dayStartHour)
            .putString("pickupMode", n.pickupMode)
            .putBoolean("countNotifications", n.countNotifications)
            .putString("customCategoryName", n.customCategoryName)
            .putStringSet("insightTypes", n.insightTypes.map { it.name }.toSet())
            .putInt("maxInsights", n.maxInsights)
            .putString("strictness", n.strictness.name)
            .putBoolean("quietEnabled", n.quietEnabled)
            .putInt("quietFrom", n.quietFrom)
            .putInt("quietUntil", n.quietUntil)
            .putString("insightNotify", n.insightNotify)
            .putBoolean("enforcementOn", n.enforcementOn)
            .putBoolean("nudgesOn", n.nudgesOn)
            .putLong("selectedPresetId", n.selectedPresetId)
            .putInt("lastFocusMinutes", n.lastFocusMinutes)
            .putBoolean("trackingConfigured", n.trackingConfigured)
            .putString("displayName", n.displayName)
            .apply()
        _settings.value = n
    }

    private fun loadFocus(): FocusState {
        val s = sp.getString("focus", null) ?: return FocusState()
        return runCatching {
            val o = JSONObject(s)
            FocusState(
                active = o.getBoolean("active"), startedAt = o.getLong("startedAt"), endsAt = o.getLong("endsAt"),
                label = o.getString("label"), mode = o.optString("mode", "SELECTED"),
                pausedPkgs = o.getJSONArray("paused").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() },
                allowedPkgs = o.optJSONArray("allowed")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
                canEnd = o.optBoolean("canEnd", true),
            )
        }.getOrDefault(FocusState())
    }

    fun setFocus(f: FocusState) {
        val o = JSONObject().put("active", f.active).put("startedAt", f.startedAt).put("endsAt", f.endsAt)
            .put("label", f.label).put("mode", f.mode).put("paused", JSONArray(f.pausedPkgs.toList()))
            .put("allowed", JSONArray(f.allowedPkgs.toList())).put("canEnd", f.canEnd)
        sp.edit().putString("focus", o.toString()).apply()
        _focus.value = f
    }

    fun getString(k: String): String? = sp.getString(k, null)
    fun putString(k: String, v: String) = sp.edit().putString(k, v).apply()

    companion object {
        @Volatile private var inst: Prefs? = null
        fun get(ctx: Context): Prefs = inst ?: synchronized(this) { inst ?: Prefs(ctx.applicationContext).also { inst = it } }
    }
}
