package com.greywolf.ebb

import android.app.Application
import com.greywolf.ebb.data.Prefs
import com.greywolf.ebb.service.EnforcerService
import com.greywolf.ebb.service.Notifs
import com.greywolf.ebb.service.Work
import com.greywolf.uplink.Uplink
import com.greywolf.uplink.UplinkConfig

class EbbApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifs.channels(this)
        runCatching { Work.schedule(this) }
        initUplink(this)
        if (Prefs.get(this).settings.value.onboarded) EnforcerService.start(this)
    }

    companion object {
        /**
         * 1.1: in-app updates through Uplink. The only network use in Ebb: it fetches a small manifest (and, when
         * you tap Download, the APK). Usage data never leaves the phone. The manifest id and release key are baked in
         * at build time (app/build.gradle.kts).
         */
        fun initUplink(app: Application) {
            Uplink.init(app, UplinkConfig(
                manifestFileId = BuildConfig.UPLINK_MANIFEST_ID,
                signerSha256 = listOf(BuildConfig.UPLINK_SIGNER_SHA256),
                appName = "Ebb",
                // Ebb's teal, light indigo and coral
                accentColors = intArrayOf(0xFF5FE3C0.toInt(), 0xFFA3AFFF.toInt(), 0xFFFF8C6B.toInt()),
                notificationIcon = R.drawable.ic_stat_ebb,
            ))
        }
    }
}
