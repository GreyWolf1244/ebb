package com.greywolf.supplydrop

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Supply Drop: in-app updates from a manifest the developer publishes (on Google Drive or any https host).
 *
 * Host app: call [init] once in Application.onCreate with a [SupplyDropConfig], then embed [SupplyDropPanel] where
 * updates belong (or start [SupplyDropActivity]) and optionally show a [SupplyDropBanner]. Everything else (checking
 * on app open, continuing after the "Install unknown apps" screen, the install confirmation, cleaning up) runs here.
 * All listeners are called on the main thread.
 */
object SupplyDrop {
    private const val TAG = "SupplyDrop"
    private const val PREFS = "supplydrop"
    private const val K_AUTO = "auto_check"
    private const val K_CHECKED_AT = "checked_at"
    private const val K_MANIFEST = "manifest"
    private const val K_READY = "ready_path"
    private const val K_AWAIT_PERM = "await_permission"
    private const val K_PENDING_VC = "pending_vc"
    private const val K_PENDING_AT = "pending_at"
    private const val K_UPDATED_FROM = "updated_from"
    const val CHANNEL_ID = "supplydrop"
    internal const val ACTION_STATUS = "com.greywolf.supplydrop.INSTALL_STATUS"

    lateinit var config: SupplyDropConfig; private set
    private lateinit var app: Application
    private lateinit var sp: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "supplydrop").apply { isDaemon = true } }
    private val listeners = LinkedHashSet<(SupplyDropState) -> Unit>()
    private var cancelFlag = AtomicBoolean(false)
    private var autoChecked = false

    val isInitialized get() = ::config.isInitialized

    var state: SupplyDropState = SupplyDropState.Idle
        private set

    // ---------------------------------------------------------------------------------------------------- setup

    fun init(application: Application, cfg: SupplyDropConfig) {
        if (isInitialized) { config = cfg; return }
        app = application; config = cfg
        sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        state = restore()
        cleanupOldDownloads()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) = onHostResumed(activity)
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
        if (selfSigners().none { it in normalizedSigners() })
            Log.w(TAG, "The installed app's signer isn't in SupplyDropConfig.signerSha256; every drop will be refused")
    }

    fun addListener(l: (SupplyDropState) -> Unit) { listeners.add(l); l(state) }
    fun removeListener(l: (SupplyDropState) -> Unit) { listeners.remove(l) }

    var autoCheck: Boolean
        get() = sp.getBoolean(K_AUTO, true)
        set(v) { sp.edit().putBoolean(K_AUTO, v).apply() }

    val lastCheckedAt: Long get() = sp.getLong(K_CHECKED_AT, 0)

    val installedVersionCode: Long get() = packageInfo(0)?.let { versionCodeOf(it) } ?: 0
    val installedVersionName: String get() = packageInfo(0)?.versionName ?: "?"

    /** Set once after an in-app update landed: the versionName it came from (for a host's "what's new" moment). */
    fun consumeUpdatedFrom(): String? = sp.getString(K_UPDATED_FROM, null)?.also { sp.edit().remove(K_UPDATED_FROM).apply() }

    // ---------------------------------------------------------------------------------------------------- actions

    /** The panel's main button. */
    fun primary(activity: Activity) {
        when (SupplyDropMachine.primary(state)) {
            SupplyDropMachine.Action.CHECK -> check()
            SupplyDropMachine.Action.DOWNLOAD -> download()
            SupplyDropMachine.Action.CANCEL -> cancel()
            SupplyDropMachine.Action.INSTALL -> install(activity)
            SupplyDropMachine.Action.ALLOW -> openInstallPermission(activity)
            SupplyDropMachine.Action.NONE -> {}
        }
    }

    fun check() {
        if (!isInitialized) return
        val before = state
        dispatch(SupplyDropEvent.CheckStarted)
        if (state === before) return
        worker.execute {
            try {
                val text = SupplyDropFetch().fetchText(config.resolvedManifestUrl())
                when (val p = SupplyDropManifest.parse(text)) {
                    is SupplyDropManifest.Parsed.Invalid -> post(SupplyDropEvent.CheckFailed(p.reason))
                    is SupplyDropManifest.Parsed.Ok -> {
                        val now = System.currentTimeMillis()
                        val outcome = SupplyDropCheck.evaluate(p.manifest, installedVersionCode, app.packageName, config.channel, config.signerSha256)
                        sp.edit().putLong(K_CHECKED_AT, now).putString(K_MANIFEST, p.manifest.toJson()).apply()
                        post(SupplyDropEvent.Checked(outcome, now))
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "check failed", e)
                post(SupplyDropEvent.CheckFailed(friendly(e, "Couldn't reach the update server")))
            }
        }
    }

    fun download() {
        val before = state
        dispatch(SupplyDropEvent.DownloadStarted)
        val s = state as? SupplyDropState.Downloading ?: return
        if (s === before) return
        val release = s.release
        val flag = AtomicBoolean(false); cancelFlag = flag
        worker.execute {
            val dest = File(dropDir(), "${app.packageName}-${release.versionCode}.apk")
            try {
                var lastPost = 0L
                val r = SupplyDropFetch().download(release.downloadUrl(), dest, progress = { b, t ->
                    val now = System.currentTimeMillis()
                    if (now - lastPost > 120 || (t > 0 && b == t)) { lastPost = now; post(SupplyDropEvent.Progress(b, t)) }
                }, cancelled = { flag.get() })
                post(SupplyDropEvent.Downloaded(r.file.path))
                when (val v = verify(r.file, release, r.sha256)) {
                    SupplyDropVerify.Result.Ok -> {
                        sp.edit().putString(K_READY, r.file.path).apply()
                        post(SupplyDropEvent.VerifiedOk)
                    }
                    is SupplyDropVerify.Result.Refused -> { r.file.delete(); post(SupplyDropEvent.VerifyFailed(v.reason)) }
                }
            } catch (e: SupplyDropFetch.Cancelled) {
                dest.delete(); post(SupplyDropEvent.Cancelled)
            } catch (e: Exception) {
                Log.w(TAG, "download failed", e)
                dest.delete()
                post(SupplyDropEvent.DownloadFailed(friendly(e, "The download failed")))
            }
        }
    }

    fun cancel() { cancelFlag.set(true) }

    fun canInstallPackages(): Boolean = Build.VERSION.SDK_INT < 26 || app.packageManager.canRequestPackageInstalls()

    /** Opens Android's "Install unknown apps" switch for this app; the install continues when the app is back in front. */
    fun openInstallPermission(activity: Activity) {
        sp.edit().putBoolean(K_AWAIT_PERM, true).apply()
        try {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
        } catch (e: Exception) {
            try { activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } catch (_: Exception) {}
        }
    }

    fun install(activity: Activity) {
        val s = state
        val (release, path) = when (s) {
            is SupplyDropState.Ready -> s.release to s.path
            is SupplyDropState.NeedsPermission -> s.release to s.path
            is SupplyDropState.Failed -> if (s.stage == SupplyDropState.Stage.INSTALL && s.release != null && s.path != null) s.release to s.path else return
            else -> return
        }
        val file = File(path)
        if (!file.exists()) { dispatch(SupplyDropEvent.FileLost); return }
        if (!canInstallPackages()) {
            if (s !is SupplyDropState.NeedsPermission) dispatch(SupplyDropEvent.PermissionNeeded)
            openInstallPermission(activity)
            return
        }
        sp.edit().remove(K_AWAIT_PERM).apply()
        dispatch(SupplyDropEvent.InstallStarted)
        try { config.beforeInstall?.invoke() } catch (e: Exception) { Log.w(TAG, "beforeInstall failed", e) }
        worker.execute {
            try {
                // check again right before installing: the file sat in the cache since it was verified
                when (val v = verify(file, release, SupplyDropFetch.sha256(file))) {
                    is SupplyDropVerify.Result.Refused -> {
                        file.delete(); sp.edit().remove(K_READY).apply()
                        post(SupplyDropEvent.InstallFailed(v.reason)); return@execute
                    }
                    SupplyDropVerify.Result.Ok -> {}
                }
                commitSession(file, release)
            } catch (e: Exception) {
                Log.w(TAG, "install failed", e)
                post(SupplyDropEvent.InstallFailed(friendly(e, "Android couldn't start the install")))
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------- install

    private fun commitSession(file: File, release: SupplyDropManifest) {
        val pi = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        try {
            pi.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                sp.edit().putLong(K_PENDING_VC, release.versionCode).putLong(K_PENDING_AT, System.currentTimeMillis())
                    .putString(K_UPDATED_FROM, installedVersionName).apply()
                val intent = Intent(app, SupplyDropInstallReceiver::class.java).setAction(ACTION_STATUS).setPackage(app.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(app, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            try { pi.abandonSession(id) } catch (_: Exception) {}
            sp.edit().remove(K_PENDING_VC).remove(K_UPDATED_FROM).apply()
            throw e
        }
    }

    /** From [SupplyDropInstallReceiver]. */
    internal fun onInstallStatus(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirm == null) { post(SupplyDropEvent.InstallFailed("Android didn't show the install screen")); return }
                try { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: Exception) { post(SupplyDropEvent.InstallFailed("Couldn't open Android's install screen")) }
            }
            PackageInstaller.STATUS_SUCCESS -> { /* the process is replaced; SupplyDropUpdatedReceiver takes over */ }
            PackageInstaller.STATUS_FAILURE_ABORTED -> { clearPending(); post(SupplyDropEvent.InstallAborted) }
            else -> { clearPending(); post(SupplyDropEvent.InstallFailed(installMessage(status, msg))) }
        }
    }

    /** From [SupplyDropUpdatedReceiver] (MY_PACKAGE_REPLACED), in the new version's process. */
    internal fun onPackageReplaced(ctx: Context) {
        if (!isInitialized) return
        val pendingVc = sp.getLong(K_PENDING_VC, -1)
        val pendingAt = sp.getLong(K_PENDING_AT, 0)
        val ours = pendingVc > 0 && installedVersionCode >= pendingVc && System.currentTimeMillis() - pendingAt < 30 * 60_000L
        clearPending()
        sp.edit().remove(K_READY).remove(K_AWAIT_PERM).apply()
        cleanupOldDownloads()
        state = restore(); emit()
        if (!ours) { sp.edit().remove(K_UPDATED_FROM).apply(); return }
        val launch = (config.launchIntent?.invoke(ctx) ?: ctx.packageManager.getLaunchIntentForPackage(ctx.packageName))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        notifyUpdated(ctx, launch)
        if (config.relaunchAfterUpdate && launch != null) {
            try { ctx.startActivity(launch) } catch (e: Exception) { Log.i(TAG, "relaunch not allowed from the background: ${e.message}") }
        }
    }

    private fun notifyUpdated(ctx: Context, launch: Intent?) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 33 && !nm.areNotificationsEnabled()) return
            if (nm.getNotificationChannel(CHANNEL_ID) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Tells you when ${SupplyDropText.NAME} installed a new version"
                })
            val pi = launch?.let { PendingIntent.getActivity(ctx, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
            val n = android.app.Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(config.notificationIcon)
                .setContentTitle("${config.appName} updated to $installedVersionName")
                .setContentText("${SupplyDropText.LANDED}. Tap to open ${config.appName}")
                .setAutoCancel(true)
                .apply { pi?.let { setContentIntent(it) } }
                .build()
            nm.notify(0x5D0D, n)
        } catch (e: Exception) { Log.w(TAG, "notify failed", e) }
    }

    // ---------------------------------------------------------------------------------------------------- verify

    private fun verify(file: File, release: SupplyDropManifest, sha: String): SupplyDropVerify.Result {
        val info = archiveInfo(file)
        val facts = SupplyDropVerify.ArchiveFacts(
            fileSha256 = sha, fileSize = file.length(),
            packageName = info?.packageName, versionCode = info?.let { versionCodeOf(it) } ?: -1,
            signerSha256s = info?.let { signerDigests(it) } ?: emptyList(),
        )
        return SupplyDropVerify.check(facts, release, app.packageName, installedVersionCode, config.signerSha256)
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(file: File): PackageInfo? {
        val pm = app.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = try { pm.getPackageArchiveInfo(file.path, flags) } catch (e: Exception) { null } ?: return null
        if (signerDigests(info).isEmpty() && Build.VERSION.SDK_INT >= 28) {
            // some Android builds leave signingInfo empty for archives; the old flag still reports the signer
            return try { pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES) } catch (e: Exception) { null } ?: info
        }
        return info
    }

    @Suppress("DEPRECATION")
    internal fun signerDigests(pi: PackageInfo): List<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) pi.signingInfo.apkContentsSigners else pi.signatures
        return sigs?.map { SupplyDropFetch.sha256(it.toByteArray()) } ?: emptyList()
    }

    private fun selfSigners(): List<String> = packageInfo(
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
    )?.let { signerDigests(it) } ?: emptyList()

    private fun normalizedSigners() = config.signerSha256.mapNotNull { SupplyDropManifest.normalizeHex(it) }

    @Suppress("DEPRECATION")
    private fun packageInfo(flags: Int): PackageInfo? = try { app.packageManager.getPackageInfo(app.packageName, flags) } catch (e: Exception) { null }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(pi: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()

    // ---------------------------------------------------------------------------------------------------- internals

    private fun onHostResumed(activity: Activity) {
        val s = state
        val path = (s as? SupplyDropState.Ready)?.path ?: (s as? SupplyDropState.NeedsPermission)?.path
        if (path != null && !File(path).exists()) {
            dispatch(SupplyDropEvent.FileLost)
        } else if (s is SupplyDropState.NeedsPermission && canInstallPackages()) {
            main.postDelayed({ if (state is SupplyDropState.NeedsPermission) install(activity) }, 350)
        }
        if (!autoChecked) {
            autoChecked = true
            if (autoCheck && System.currentTimeMillis() - lastCheckedAt >= config.autoCheckIntervalMs && online() && !state.busy) check()
        }
    }

    private fun restore(): SupplyDropState {
        val checkedAt = sp.getLong(K_CHECKED_AT, 0)
        val m = (SupplyDropManifest.parse(sp.getString(K_MANIFEST, null)) as? SupplyDropManifest.Parsed.Ok)?.manifest
            ?: return if (checkedAt > 0) SupplyDropState.UpToDate(checkedAt) else SupplyDropState.Idle
        return when (val o = SupplyDropCheck.evaluate(m, installedVersionCode, app.packageName, config.channel, config.signerSha256)) {
            is SupplyDropCheck.Outcome.Available -> {
                val ready = sp.getString(K_READY, null)?.takeIf { File(it).exists() && it.endsWith("-${m.versionCode}.apk") }
                when {
                    ready == null -> SupplyDropState.Available(m, checkedAt)
                    // Android may restart the app when "Install unknown apps" is switched on: pick up where we were
                    // (onHostResumed continues the install once the permission is there)
                    sp.getBoolean(K_AWAIT_PERM, false) -> SupplyDropState.NeedsPermission(m, ready)
                    else -> SupplyDropState.Ready(m, ready)
                }
            }
            is SupplyDropCheck.Outcome.TooOld -> SupplyDropState.TooOld(m, checkedAt)
            else -> if (checkedAt > 0) SupplyDropState.UpToDate(checkedAt) else SupplyDropState.Idle
        }
    }

    private fun dropDir() = File(app.cacheDir, "supplydrop").apply { mkdirs() }

    /** Deletes downloads that are no newer than what's installed (and stray .part files). */
    private fun cleanupOldDownloads() {
        val installed = installedVersionCode
        dropDir().listFiles()?.forEach { f ->
            val vc = f.name.removeSuffix(".part").removeSuffix(".apk").substringAfterLast('-').toLongOrNull()
            if (f.name.endsWith(".part") || vc == null || vc <= installed) f.delete()
        }
        val ready = sp.getString(K_READY, null)
        if (ready != null && !File(ready).exists()) sp.edit().remove(K_READY).apply()
    }

    private fun clearPending() { sp.edit().remove(K_PENDING_VC).remove(K_PENDING_AT).apply() }

    private fun online(): Boolean = try {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (e: Exception) { true }

    private fun installMessage(status: Int, msg: String?): String = when (status) {
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "Android refused it: it conflicts with the installed app (different signing key?)"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This phone can't run that version"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough free space to install"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the install"
        PackageInstaller.STATUS_FAILURE_INVALID -> "Android says the APK is invalid"
        else -> "The install failed" + (msg?.let { " ($it)" } ?: "")
    }

    private fun friendly(e: Exception, fallback: String): String = when (e) {
        is SupplyDropFetch.FetchException -> e.message ?: fallback
        is java.net.UnknownHostException -> "No internet connection"
        is java.net.SocketTimeoutException -> "The connection timed out"
        is java.io.IOException -> if (e.message?.contains("ENOSPC") == true) "Not enough free space" else fallback
        else -> fallback
    }

    private fun post(e: SupplyDropEvent) { main.post { dispatch(e) } }

    private fun dispatch(e: SupplyDropEvent) {
        val next = SupplyDropMachine.reduce(state, e)
        if (e is SupplyDropEvent.InstallFailed || e is SupplyDropEvent.FileLost) sp.edit().remove(K_AWAIT_PERM).apply()
        if (e == SupplyDropEvent.FileLost) sp.edit().remove(K_READY).apply()
        if (next == state) return
        state = next
        emit()
    }

    private fun emit() { for (l in listeners.toList()) l(state) }
}
