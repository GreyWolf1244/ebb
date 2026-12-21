package com.greywolf.supplydrop

/**
 * Every word Supply Drop shows. The brand name lives in [NAME] only; the "drop" vocabulary is here too, so renaming
 * the update system later is a change to this one file (plus class names, which users never see).
 */
object SupplyDropText {
    /** The brand. Change this (and the drop words below) to rename the update system everywhere in the UI. */
    const val NAME = "Supply Drop"

    const val TITLE = NAME
    const val SUBTITLE = "Updates for this app, straight from the source"
    const val CHECK = "Check for a drop"
    const val CHECKING = "Scanning the skies\u2026"
    const val UP_TO_DATE = "You're up to date"
    const val INCOMING = "Incoming drop"
    const val LANDED = "Drop landed"
    const val DOWNLOAD = "Grab it"
    const val DOWNLOADING = "Dropping in"
    const val VERIFYING = "Checking the crate\u2026"
    const val INSTALL = "Install update"
    const val INSTALLING = "Installing\u2026"
    const val CANCEL = "Cancel"
    const val RETRY = "Try again"
    const val ALLOW = "Allow updates"
    const val AUTO_CHECK = "Check automatically"
    const val AUTO_CHECK_HELP = "Look for a new drop when the app opens, at most once a day. Never downloads by itself"
    const val NOTES = "What's in the crate"
    const val TRUST = "Every drop is checked against this app's own signing key before it can install. Nothing installs without your OK."

    fun newDrop(versionName: String) = "New drop: $versionName"
    fun current(app: String, versionName: String) = "$app $versionName"
    fun bannerLine(app: String, versionName: String) = "$app $versionName is ready to grab"
    fun landedLine(versionName: String) = "$versionName is downloaded and checked. Tap Install"
    fun permissionLine(app: String) =
        "Android needs your OK once to let $app install its own updates. Turn on \u201cAllow from this source\u201d, then come back"
    fun tooOld(versionName: String) =
        "$versionName can't be installed from this version. Install it once by hand from the APK; after that, drops work again"
    fun lastChecked(ago: String) = "Last checked $ago"
    fun size(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000 -> "${bytes / 1_000} kB"
        else -> "$bytes B"
    }
    fun ago(ms: Long): String {
        val s = ms / 1000
        return when {
            s < 60 -> "just now"
            s < 3600 -> "${s / 60} min ago"
            s < 86_400 -> "${s / 3600} h ago"
            else -> "${s / 86_400} d ago"
        }
    }
}
