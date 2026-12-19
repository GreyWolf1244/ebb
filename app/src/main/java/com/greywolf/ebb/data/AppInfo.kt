package com.greywolf.ebb.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.greywolf.ebb.core.Category
import java.util.concurrent.ConcurrentHashMap

data class InstalledApp(val pkg: String, val label: String, val category: Category)

/** Labels, icons and categories for packages, cached. */
class AppInfo private constructor(private val ctx: Context) {
    private val pm = ctx.packageManager
    private val labels = ConcurrentHashMap<String, String>()
    private val cats = ConcurrentHashMap<String, Category>()
    @Volatile var overrides: Map<String, Category> = emptyMap()

    val launchers: Set<String> by lazy {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        pm.queryIntentActivities(i, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.toSet()
    }

    /** Packages never counted as "app use": Ebb itself, launchers, system UI, the lock screen. */
    fun isInfra(pkg: String): Boolean = pkg == ctx.packageName || pkg in launchers || pkg == "android" ||
        pkg == "com.android.systemui" || pkg.startsWith("com.android.permissioncontroller") ||
        pkg == "com.google.android.permissioncontroller" || pkg == "com.android.settings.intelligence"

    fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrElse { prettify(pkg) }
    }

    fun icon(pkg: String): Drawable? = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

    fun category(pkg: String): Category = overrides[pkg] ?: cats.getOrPut(pkg) { detect(pkg) }

    fun systemCategory(pkg: String): Category = cats.getOrPut(pkg) { detect(pkg) }

    private fun detect(pkg: String): Category {
        guess(pkg)?.let { return it }
        val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return Category.OTHER
        return when (ai.category) {
            ApplicationInfo.CATEGORY_VIDEO -> Category.VIDEO
            ApplicationInfo.CATEGORY_SOCIAL -> Category.SOCIAL
            ApplicationInfo.CATEGORY_AUDIO -> Category.MUSIC
            ApplicationInfo.CATEGORY_GAME -> Category.GAMES
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> Category.PRODUCTIVITY
            else -> if (ai.flags and ApplicationInfo.FLAG_IS_GAME != 0) Category.GAMES else Category.OTHER
        }
    }

    fun launchableApps(): List<InstalledApp> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.distinct()
            .filter { !isInfra(it) }
            .map { InstalledApp(it, label(it), category(it)) }
            .sortedBy { it.label.lowercase() }
    }

    companion object {
        @Volatile private var inst: AppInfo? = null
        fun get(ctx: Context): AppInfo = inst ?: synchronized(this) { inst ?: AppInfo(ctx.applicationContext).also { inst = it } }

        fun prettify(pkg: String) = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }

        private val school = listOf("vex", "classroom", "khan", "quizlet", "duolingo", "desmos", "canvas", "schoology", "brainly",
            "photomath", "wolfram", "socratic", "edpuzzle", "gauth", "remind", "studyquill", "anki", "notability", "mathway", "bible")
        private val social = listOf("discord", "instagram", "snapchat", "whatsapp", "facebook", "messenger", "reddit", "twitter",
            "com.x.", "tumblr", "pinterest", "telegram", "threads", "bereal", "zhiliaoapp", "tiktok", "signal", "groupme")
        private val video = listOf("youtube", "netflix", "twitch", "hulu", "disney", "primevideo", "crunchyroll", "plex", "vimeo")
        private val music = listOf("spotify", "music", "pandora", "soundcloud", "audible", "podcast", "deezer", "tidal")

        fun guess(pkg: String): Category? {
            val p = pkg.lowercase()
            return when {
                video.any { p.contains(it) } && !p.contains("music") -> Category.VIDEO
                school.any { p.contains(it) } -> Category.SCHOOL
                social.any { p.contains(it) } -> Category.SOCIAL
                music.any { p.contains(it) } -> Category.MUSIC
                else -> null
            }
        }
    }
}
