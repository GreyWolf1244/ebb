package com.greywolf.uplink

/**
 * Every word Uplink shows. The brand name lives in [NAME] only; the signal vocabulary is here too, so renaming
 * the update system again is a change to this one file (plus class names, which users never see).
 * (Uplink was called "Supply Drop" until Wisp 1.13 / Ebb 1.1.2; its storage names are kept, see UplinkStorage.)
 */
object UplinkText {
    /** The brand. Change this (and the signal words below) to rename the update system everywhere in the UI. */
    const val NAME = "Uplink"

    const val TITLE = NAME
    const val SUBTITLE = "New versions of this app, beamed straight in"
    const val CHECK = "Check uplink"
    const val CHECKING = "Scanning for a signal\u2026"
    const val UP_TO_DATE = "You're up to date"
    const val INCOMING = "Incoming transmission"
    const val RECEIVED = "Received"
    const val DOWNLOAD = "Download"
    const val DOWNLOADING = "Receiving"
    const val VERIFYING = "Verifying the signal\u2026"
    const val INSTALL = "Install update"
    const val INSTALLING = "Installing\u2026"
    const val CANCEL = "Cancel"
    const val RETRY = "Try again"
    const val ALLOW = "Allow updates"
    const val AUTO_CHECK = "Check automatically"
    const val AUTO_CHECK_HELP = "Look for a new update when the app opens, at most once a day. Never downloads by itself"
    const val NOTES = "What's new"
    const val TRUST = "Every update is checked against this app's own signing key before it can install. Nothing installs without your OK."
    const val UPDATED_NOTE = "Installed over the uplink"

    fun newUpdate(versionName: String) = "New update: $versionName"
    fun current(app: String, versionName: String) = "$app $versionName"
    fun bannerLine(app: String, versionName: String) = "$app $versionName is ready to download"
    fun receivedLine(versionName: String) = "$versionName is downloaded and checked. Tap Install"
    fun permissionLine(app: String) =
        "Android needs your OK once to let $app install its own updates. Turn on \u201cAllow from this source\u201d, then come back"
    fun tooOld(versionName: String) =
        "$versionName can't be installed from this version. Install it once by hand from the APK; after that, updates arrive here again"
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
