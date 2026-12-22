package com.greywolf.uplink

/** Where an update stands. Pure; [UplinkMachine.reduce] is the only way it changes. */
sealed class UplinkState {
    /** Nothing checked yet this install. */
    object Idle : UplinkState()
    data class Checking(val previous: UplinkState) : UplinkState()
    data class UpToDate(val checkedAt: Long) : UplinkState()
    data class Available(val release: UplinkManifest, val checkedAt: Long) : UplinkState()
    data class TooOld(val release: UplinkManifest, val checkedAt: Long) : UplinkState()
    data class Downloading(val release: UplinkManifest, val bytes: Long, val total: Long) : UplinkState() {
        /** 0..1, or -1 when the size is unknown. */
        val fraction: Float get() {
            val t = if (total > 0) total else release.apkSize
            return if (t > 0) (bytes.toFloat() / t).coerceIn(0f, 1f) else -1f
        }
    }
    data class Verifying(val release: UplinkManifest, val path: String) : UplinkState()
    /** Downloaded and verified ("Update received"). */
    data class Ready(val release: UplinkManifest, val path: String) : UplinkState()
    /** Waiting for "Install unknown apps" for this app. */
    data class NeedsPermission(val release: UplinkManifest, val path: String) : UplinkState()
    data class Installing(val release: UplinkManifest, val path: String) : UplinkState()
    data class Failed(val stage: Stage, val message: String, val release: UplinkManifest?, val path: String?) : UplinkState()

    enum class Stage { CHECK, DOWNLOAD, VERIFY, INSTALL }

    /** The release this state is about, if any. */
    val releaseOrNull: UplinkManifest? get() = when (this) {
        is Available -> release; is TooOld -> release; is Downloading -> release; is Verifying -> release
        is Ready -> release; is NeedsPermission -> release; is Installing -> release; is Failed -> release
        is Checking -> previous.releaseOrNull
        else -> null
    }

    /** Something worth a banner on the host's home screen. */
    val hasUpdate: Boolean get() = when (this) {
        is Available, is Downloading, is Verifying, is Ready, is NeedsPermission, is Installing -> true
        is Checking -> previous.hasUpdate
        is Failed -> releaseOrNull != null && stage != Stage.CHECK
        else -> false
    }

    val busy: Boolean get() = this is Checking || this is Downloading || this is Verifying || this is Installing
}

sealed class UplinkEvent {
    object CheckStarted : UplinkEvent()
    data class Checked(val outcome: UplinkCheck.Outcome, val now: Long) : UplinkEvent()
    data class CheckFailed(val message: String) : UplinkEvent()
    object DownloadStarted : UplinkEvent()
    data class Progress(val bytes: Long, val total: Long) : UplinkEvent()
    data class Downloaded(val path: String) : UplinkEvent()
    data class DownloadFailed(val message: String) : UplinkEvent()
    object Cancelled : UplinkEvent()
    object VerifiedOk : UplinkEvent()
    data class VerifyFailed(val message: String) : UplinkEvent()
    object PermissionNeeded : UplinkEvent()
    object InstallStarted : UplinkEvent()
    /** The user backed out of Android's install dialog: the verified APK is still there. */
    object InstallAborted : UplinkEvent()
    data class InstallFailed(val message: String) : UplinkEvent()
    /** The APK on disk vanished (cache cleared): go back to Available. */
    object FileLost : UplinkEvent()
}

object UplinkMachine {
    fun reduce(s: UplinkState, e: UplinkEvent): UplinkState = when (e) {
        UplinkEvent.CheckStarted -> if (s.busy || s is UplinkState.Ready || s is UplinkState.NeedsPermission) s
            else UplinkState.Checking(if (s is UplinkState.Failed && s.stage == UplinkState.Stage.CHECK) UplinkState.Idle else s)
        is UplinkEvent.Checked -> if (s !is UplinkState.Checking) s else when (val o = e.outcome) {
            UplinkCheck.Outcome.UpToDate -> UplinkState.UpToDate(e.now)
            is UplinkCheck.Outcome.Available -> UplinkState.Available(o.release, e.now)
            is UplinkCheck.Outcome.TooOld -> UplinkState.TooOld(o.release, e.now)
            is UplinkCheck.Outcome.Mismatch -> UplinkState.Failed(UplinkState.Stage.CHECK, o.reason, null, null)
        }
        is UplinkEvent.CheckFailed -> if (s !is UplinkState.Checking) s
            else UplinkState.Failed(UplinkState.Stage.CHECK, e.message, null, null)
        UplinkEvent.DownloadStarted -> {
            val r = s.releaseOrNull
            val canStart = s is UplinkState.Available ||
                (s is UplinkState.Failed && (s.stage == UplinkState.Stage.DOWNLOAD || s.stage == UplinkState.Stage.VERIFY))
            if (canStart && r != null) UplinkState.Downloading(r, 0, -1) else s
        }
        is UplinkEvent.Progress -> if (s is UplinkState.Downloading) s.copy(bytes = e.bytes, total = e.total) else s
        is UplinkEvent.Downloaded -> if (s is UplinkState.Downloading) UplinkState.Verifying(s.release, e.path) else s
        is UplinkEvent.DownloadFailed -> if (s is UplinkState.Downloading)
            UplinkState.Failed(UplinkState.Stage.DOWNLOAD, e.message, s.release, null) else s
        UplinkEvent.Cancelled -> if (s is UplinkState.Downloading) UplinkState.Available(s.release, System.currentTimeMillis()) else s
        UplinkEvent.VerifiedOk -> if (s is UplinkState.Verifying) UplinkState.Ready(s.release, s.path) else s
        is UplinkEvent.VerifyFailed -> if (s is UplinkState.Verifying)
            UplinkState.Failed(UplinkState.Stage.VERIFY, e.message, s.release, null) else s
        UplinkEvent.PermissionNeeded -> when (s) {
            is UplinkState.Ready -> UplinkState.NeedsPermission(s.release, s.path)
            is UplinkState.Installing -> UplinkState.NeedsPermission(s.release, s.path)
            else -> s
        }
        UplinkEvent.InstallStarted -> when (s) {
            is UplinkState.Ready -> UplinkState.Installing(s.release, s.path)
            is UplinkState.NeedsPermission -> UplinkState.Installing(s.release, s.path)
            is UplinkState.Failed -> if (s.stage == UplinkState.Stage.INSTALL && s.release != null && s.path != null)
                UplinkState.Installing(s.release, s.path) else s
            else -> s
        }
        UplinkEvent.InstallAborted -> if (s is UplinkState.Installing) UplinkState.Ready(s.release, s.path) else s
        is UplinkEvent.InstallFailed -> when (s) {
            is UplinkState.Installing -> UplinkState.Failed(UplinkState.Stage.INSTALL, e.message, s.release, s.path)
            is UplinkState.NeedsPermission -> UplinkState.Failed(UplinkState.Stage.INSTALL, e.message, s.release, s.path)
            else -> s
        }
        UplinkEvent.FileLost -> when (s) {
            is UplinkState.Ready, is UplinkState.NeedsPermission ->
                UplinkState.Available(s.releaseOrNull!!, System.currentTimeMillis())
            is UplinkState.Failed -> if (s.stage == UplinkState.Stage.INSTALL && s.release != null)
                UplinkState.Available(s.release, System.currentTimeMillis()) else s
            else -> s
        }
    }

    /** The one main button for a state. */
    enum class Action { CHECK, DOWNLOAD, CANCEL, INSTALL, ALLOW, NONE }

    fun primary(s: UplinkState): Action = when (s) {
        UplinkState.Idle, is UplinkState.UpToDate, is UplinkState.TooOld -> Action.CHECK
        is UplinkState.Checking, is UplinkState.Verifying, is UplinkState.Installing -> Action.NONE
        is UplinkState.Available -> Action.DOWNLOAD
        is UplinkState.Downloading -> Action.CANCEL
        is UplinkState.Ready -> Action.INSTALL
        is UplinkState.NeedsPermission -> Action.ALLOW
        is UplinkState.Failed -> when (s.stage) {
            UplinkState.Stage.CHECK -> Action.CHECK
            UplinkState.Stage.DOWNLOAD, UplinkState.Stage.VERIFY -> if (s.release != null) Action.DOWNLOAD else Action.CHECK
            UplinkState.Stage.INSTALL -> if (s.path != null) Action.INSTALL else Action.CHECK
        }
    }

    fun label(s: UplinkState, a: Action = primary(s)): String = when (a) {
        Action.CHECK -> UplinkText.CHECK
        Action.DOWNLOAD -> if (s is UplinkState.Failed) UplinkText.RETRY
            else s.releaseOrNull?.let { r -> UplinkText.size(r.apkSize).let { if (it.isEmpty()) UplinkText.DOWNLOAD else "${UplinkText.DOWNLOAD} \u00b7 $it" } } ?: UplinkText.DOWNLOAD
        Action.CANCEL -> UplinkText.CANCEL
        Action.INSTALL -> if (s is UplinkState.Failed) UplinkText.RETRY else UplinkText.INSTALL
        Action.ALLOW -> UplinkText.ALLOW
        Action.NONE -> when (s) {
            is UplinkState.Checking -> UplinkText.CHECKING
            is UplinkState.Verifying -> UplinkText.VERIFYING
            else -> UplinkText.INSTALLING
        }
    }

    /** The status line under the version. */
    fun status(s: UplinkState, app: String, now: Long): String = when (s) {
        UplinkState.Idle -> "Tap ${UplinkText.CHECK.lowercase()} to see if a newer $app is waiting"
        is UplinkState.Checking -> UplinkText.CHECKING
        is UplinkState.UpToDate -> "${UplinkText.UP_TO_DATE} \u00b7 ${UplinkText.lastChecked(UplinkText.ago(now - s.checkedAt)).lowercase()}"
        is UplinkState.Available -> UplinkText.newUpdate(s.release.versionName)
        is UplinkState.TooOld -> UplinkText.tooOld(s.release.versionName)
        is UplinkState.Downloading -> {
            val f = s.fraction
            if (f >= 0) "${UplinkText.DOWNLOADING} \u00b7 ${(f * 100).toInt()}% of ${UplinkText.size(if (s.total > 0) s.total else s.release.apkSize)}"
            else "${UplinkText.DOWNLOADING} \u00b7 ${UplinkText.size(s.bytes)}"
        }
        is UplinkState.Verifying -> UplinkText.VERIFYING
        is UplinkState.Ready -> "${UplinkText.RECEIVED} \u00b7 ${UplinkText.receivedLine(s.release.versionName)}"
        is UplinkState.NeedsPermission -> UplinkText.permissionLine(app)
        is UplinkState.Installing -> UplinkText.INSTALLING
        is UplinkState.Failed -> s.message
    }
}
