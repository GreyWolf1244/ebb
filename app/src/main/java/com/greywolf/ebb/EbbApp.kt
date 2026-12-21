package com.greywolf.ebb

import android.app.Application
import com.greywolf.ebb.data.Prefs
import com.greywolf.ebb.service.EnforcerService
import com.greywolf.ebb.service.Notifs
import com.greywolf.ebb.service.Work
import com.greywolf.supplydrop.SupplyDrop
import com.greywolf.supplydrop.SupplyDropConfig

class EbbApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifs.channels(this)
        runCatching { Work.schedule(this) }
        initSupplyDrop(this)
        if (Prefs.get(this).settings.value.onboarded) EnforcerService.start(this)
    }

    companion object {
        /**
         * 1.1: in-app updates through Supply Drop. The only network use in Ebb: it fetches a small manifest (and, when
         * you tap Grab it, the APK). Usage data never leaves the phone. The manifest id and release key are baked in
         * at build time (app/build.gradle.kts).
         */
        fun initSupplyDrop(app: Application) {
            SupplyDrop.init(app, SupplyDropConfig(
                manifestFileId = BuildConfig.DROP_MANIFEST_ID,
                signerSha256 = listOf(BuildConfig.DROP_SIGNER_SHA256),
                appName = "Ebb",
                // Ebb's teal, light indigo and coral
                accentColors = intArrayOf(0xFF5FE3C0.toInt(), 0xFFA3AFFF.toInt(), 0xFFFF8C6B.toInt()),
                notificationIcon = R.drawable.ic_stat_ebb,
            ))
        }
    }
}
