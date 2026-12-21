package com.greywolf.supplydrop

import android.content.Context
import android.content.Intent

/**
 * What a host app tells Supply Drop. Nothing app-specific lives in the library; it all comes in here.
 *
 * @param manifestFileId Drive file id of this app's (and channel's) manifest, shared "Anyone with the link: Viewer".
 * @param manifestUrl alternative to [manifestFileId]: any https URL serving the manifest JSON.
 * @param signerSha256 SHA-256 of the signing certificate(s) the app is signed with (lowercase hex; colons allowed).
 *   A drop is installed only when every signer of the downloaded APK is in this list.
 * @param appName shown in the UI ("Wisp 1.12.0").
 * @param accentColors 2–3 ARGB colours for the glass gradients (button, progress, crate glyph).
 * @param channel must equal the manifest's `channel` (default "stable").
 * @param beforeInstall called on the main thread right before the install session is committed (record anything
 *   you want to check after the update, e.g. whether an accessibility service was on).
 * @param relaunchAfterUpdate after Android replaces the app, try to bring it back to the front (works when the app
 *   may start activities from the background, e.g. it holds "Display over other apps"); a tap-to-open notification is
 *   posted either way.
 * @param launchIntent what to open after an update / from the notification; default: the app's launcher activity.
 * @param notificationIcon small icon for the "updated" notification.
 */
data class SupplyDropConfig(
    val manifestFileId: String? = null,
    val manifestUrl: String? = null,
    val signerSha256: List<String>,
    val appName: String,
    val accentColors: IntArray = intArrayOf(0xFF9FEFF2.toInt(), 0xFFC9B6FF.toInt(), 0xFFFFC2E8.toInt()),
    val channel: String = SupplyDropManifest.DEFAULT_CHANNEL,
    val autoCheckIntervalMs: Long = 24L * 3600 * 1000,
    val beforeInstall: (() -> Unit)? = null,
    val relaunchAfterUpdate: Boolean = true,
    val launchIntent: ((Context) -> Intent?)? = null,
    val notificationIcon: Int = android.R.drawable.stat_sys_download_done,
) {
    init {
        require(manifestFileId != null || manifestUrl != null) { "Supply Drop needs manifestFileId or manifestUrl" }
        require(signerSha256.isNotEmpty()) { "Supply Drop needs the app's signer SHA-256" }
        require(accentColors.size >= 2) { "Give at least two accent colours" }
    }

    fun resolvedManifestUrl(): String = manifestUrl ?: SupplyDropDrive.downloadUrl(manifestFileId!!)
}
