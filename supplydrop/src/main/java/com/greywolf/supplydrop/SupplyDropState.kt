package com.greywolf.supplydrop

/** Where an update stands. Pure; [SupplyDropMachine.reduce] is the only way it changes. */
sealed class SupplyDropState {
    /** Nothing checked yet this install. */
    object Idle : SupplyDropState()
    data class Checking(val previous: SupplyDropState) : SupplyDropState()
    data class UpToDate(val checkedAt: Long) : SupplyDropState()
    data class Available(val release: SupplyDropManifest, val checkedAt: Long) : SupplyDropState()
    data class TooOld(val release: SupplyDropManifest, val checkedAt: Long) : SupplyDropState()
    data class Downloading(val release: SupplyDropManifest, val bytes: Long, val total: Long) : SupplyDropState() {
        /** 0..1, or -1 when the size is unknown. */
        val fraction: Float get() {
            val t = if (total > 0) total else release.apkSize
            return if (t > 0) (bytes.toFloat() / t).coerceIn(0f, 1f) else -1f
        }
    }
    data class Verifying(val release: SupplyDropManifest, val path: String) : SupplyDropState()
    /** Downloaded and verified ("Drop landed"). */
    data class Ready(val release: SupplyDropManifest, val path: String) : SupplyDropState()
    /** Waiting for "Install unknown apps" for this app. */
    data class NeedsPermission(val release: SupplyDropManifest, val path: String) : SupplyDropState()
    data class Installing(val release: SupplyDropManifest, val path: String) : SupplyDropState()
    data class Failed(val stage: Stage, val message: String, val release: SupplyDropManifest?, val path: String?) : SupplyDropState()

    enum class Stage { CHECK, DOWNLOAD, VERIFY, INSTALL }

    /** The release this state is about, if any. */
    val releaseOrNull: SupplyDropManifest? get() = when (this) {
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

sealed class SupplyDropEvent {
    object CheckStarted : SupplyDropEvent()
    data class Checked(val outcome: SupplyDropCheck.Outcome, val now: Long) : SupplyDropEvent()
    data class CheckFailed(val message: String) : SupplyDropEvent()
    object DownloadStarted : SupplyDropEvent()
    data class Progress(val bytes: Long, val total: Long) : SupplyDropEvent()
    data class Downloaded(val path: String) : SupplyDropEvent()
    data class DownloadFailed(val message: String) : SupplyDropEvent()
    object Cancelled : SupplyDropEvent()
    object VerifiedOk : SupplyDropEvent()
    data class VerifyFailed(val message: String) : SupplyDropEvent()
    object PermissionNeeded : SupplyDropEvent()
    object InstallStarted : SupplyDropEvent()
    /** The user backed out of Android's install dialog: the verified APK is still there. */
    object InstallAborted : SupplyDropEvent()
    data class InstallFailed(val message: String) : SupplyDropEvent()
    /** The APK on disk vanished (cache cleared): go back to Available. */
    object FileLost : SupplyDropEvent()
}

object SupplyDropMachine {
    fun reduce(s: SupplyDropState, e: SupplyDropEvent): SupplyDropState = when (e) {
        SupplyDropEvent.CheckStarted -> if (s.busy || s is SupplyDropState.Ready || s is SupplyDropState.NeedsPermission) s
            else SupplyDropState.Checking(if (s is SupplyDropState.Failed && s.stage == SupplyDropState.Stage.CHECK) SupplyDropState.Idle else s)
        is SupplyDropEvent.Checked -> if (s !is SupplyDropState.Checking) s else when (val o = e.outcome) {
            SupplyDropCheck.Outcome.UpToDate -> SupplyDropState.UpToDate(e.now)
            is SupplyDropCheck.Outcome.Available -> SupplyDropState.Available(o.release, e.now)
            is SupplyDropCheck.Outcome.TooOld -> SupplyDropState.TooOld(o.release, e.now)
            is SupplyDropCheck.Outcome.Mismatch -> SupplyDropState.Failed(SupplyDropState.Stage.CHECK, o.reason, null, null)
        }
        is SupplyDropEvent.CheckFailed -> if (s !is SupplyDropState.Checking) s
            else SupplyDropState.Failed(SupplyDropState.Stage.CHECK, e.message, null, null)
        SupplyDropEvent.DownloadStarted -> {
            val r = s.releaseOrNull
            val canStart = s is SupplyDropState.Available ||
                (s is SupplyDropState.Failed && (s.stage == SupplyDropState.Stage.DOWNLOAD || s.stage == SupplyDropState.Stage.VERIFY))
            if (canStart && r != null) SupplyDropState.Downloading(r, 0, -1) else s
        }
        is SupplyDropEvent.Progress -> if (s is SupplyDropState.Downloading) s.copy(bytes = e.bytes, total = e.total) else s
        is SupplyDropEvent.Downloaded -> if (s is SupplyDropState.Downloading) SupplyDropState.Verifying(s.release, e.path) else s
        is SupplyDropEvent.DownloadFailed -> if (s is SupplyDropState.Downloading)
            SupplyDropState.Failed(SupplyDropState.Stage.DOWNLOAD, e.message, s.release, null) else s
        SupplyDropEvent.Cancelled -> if (s is SupplyDropState.Downloading) SupplyDropState.Available(s.release, System.currentTimeMillis()) else s
        SupplyDropEvent.VerifiedOk -> if (s is SupplyDropState.Verifying) SupplyDropState.Ready(s.release, s.path) else s
        is SupplyDropEvent.VerifyFailed -> if (s is SupplyDropState.Verifying)
            SupplyDropState.Failed(SupplyDropState.Stage.VERIFY, e.message, s.release, null) else s
        SupplyDropEvent.PermissionNeeded -> when (s) {
            is SupplyDropState.Ready -> SupplyDropState.NeedsPermission(s.release, s.path)
            is SupplyDropState.Installing -> SupplyDropState.NeedsPermission(s.release, s.path)
            else -> s
        }
        SupplyDropEvent.InstallStarted -> when (s) {
            is SupplyDropState.Ready -> SupplyDropState.Installing(s.release, s.path)
            is SupplyDropState.NeedsPermission -> SupplyDropState.Installing(s.release, s.path)
            is SupplyDropState.Failed -> if (s.stage == SupplyDropState.Stage.INSTALL && s.release != null && s.path != null)
                SupplyDropState.Installing(s.release, s.path) else s
            else -> s
        }
        SupplyDropEvent.InstallAborted -> if (s is SupplyDropState.Installing) SupplyDropState.Ready(s.release, s.path) else s
        is SupplyDropEvent.InstallFailed -> when (s) {
            is SupplyDropState.Installing -> SupplyDropState.Failed(SupplyDropState.Stage.INSTALL, e.message, s.release, s.path)
            is SupplyDropState.NeedsPermission -> SupplyDropState.Failed(SupplyDropState.Stage.INSTALL, e.message, s.release, s.path)
            else -> s
        }
        SupplyDropEvent.FileLost -> when (s) {
            is SupplyDropState.Ready, is SupplyDropState.NeedsPermission ->
                SupplyDropState.Available(s.releaseOrNull!!, System.currentTimeMillis())
            is SupplyDropState.Failed -> if (s.stage == SupplyDropState.Stage.INSTALL && s.release != null)
                SupplyDropState.Available(s.release, System.currentTimeMillis()) else s
            else -> s
        }
    }

    /** The one main button for a state. */
    enum class Action { CHECK, DOWNLOAD, CANCEL, INSTALL, ALLOW, NONE }

    fun primary(s: SupplyDropState): Action = when (s) {
        SupplyDropState.Idle, is SupplyDropState.UpToDate, is SupplyDropState.TooOld -> Action.CHECK
        is SupplyDropState.Checking, is SupplyDropState.Verifying, is SupplyDropState.Installing -> Action.NONE
        is SupplyDropState.Available -> Action.DOWNLOAD
        is SupplyDropState.Downloading -> Action.CANCEL
        is SupplyDropState.Ready -> Action.INSTALL
        is SupplyDropState.NeedsPermission -> Action.ALLOW
        is SupplyDropState.Failed -> when (s.stage) {
            SupplyDropState.Stage.CHECK -> Action.CHECK
            SupplyDropState.Stage.DOWNLOAD, SupplyDropState.Stage.VERIFY -> if (s.release != null) Action.DOWNLOAD else Action.CHECK
            SupplyDropState.Stage.INSTALL -> if (s.path != null) Action.INSTALL else Action.CHECK
        }
    }

    fun label(s: SupplyDropState, a: Action = primary(s)): String = when (a) {
        Action.CHECK -> SupplyDropText.CHECK
        Action.DOWNLOAD -> if (s is SupplyDropState.Failed) SupplyDropText.RETRY
            else s.releaseOrNull?.let { r -> SupplyDropText.size(r.apkSize).let { if (it.isEmpty()) SupplyDropText.DOWNLOAD else "${SupplyDropText.DOWNLOAD} \u00b7 $it" } } ?: SupplyDropText.DOWNLOAD
        Action.CANCEL -> SupplyDropText.CANCEL
        Action.INSTALL -> if (s is SupplyDropState.Failed) SupplyDropText.RETRY else SupplyDropText.INSTALL
        Action.ALLOW -> SupplyDropText.ALLOW
        Action.NONE -> when (s) {
            is SupplyDropState.Checking -> SupplyDropText.CHECKING
            is SupplyDropState.Verifying -> SupplyDropText.VERIFYING
            else -> SupplyDropText.INSTALLING
        }
    }

    /** The status line under the version. */
    fun status(s: SupplyDropState, app: String, now: Long): String = when (s) {
        SupplyDropState.Idle -> "Tap ${SupplyDropText.CHECK.lowercase()} to see if a newer $app is waiting"
        is SupplyDropState.Checking -> SupplyDropText.CHECKING
        is SupplyDropState.UpToDate -> "${SupplyDropText.UP_TO_DATE} \u00b7 ${SupplyDropText.lastChecked(SupplyDropText.ago(now - s.checkedAt)).lowercase()}"
        is SupplyDropState.Available -> SupplyDropText.newDrop(s.release.versionName)
        is SupplyDropState.TooOld -> SupplyDropText.tooOld(s.release.versionName)
        is SupplyDropState.Downloading -> {
            val f = s.fraction
            if (f >= 0) "${SupplyDropText.DOWNLOADING} \u00b7 ${(f * 100).toInt()}% of ${SupplyDropText.size(if (s.total > 0) s.total else s.release.apkSize)}"
            else "${SupplyDropText.DOWNLOADING} \u00b7 ${SupplyDropText.size(s.bytes)}"
        }
        is SupplyDropState.Verifying -> SupplyDropText.VERIFYING
        is SupplyDropState.Ready -> "${SupplyDropText.LANDED} \u00b7 ${SupplyDropText.landedLine(s.release.versionName)}"
        is SupplyDropState.NeedsPermission -> SupplyDropText.permissionLine(app)
        is SupplyDropState.Installing -> SupplyDropText.INSTALLING
        is SupplyDropState.Failed -> s.message
    }
}
