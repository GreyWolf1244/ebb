package com.greywolf.ebb

import android.app.Application
import com.greywolf.ebb.data.Prefs
import com.greywolf.ebb.service.EnforcerService
import com.greywolf.ebb.service.Notifs
import com.greywolf.ebb.service.Work

class EbbApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifs.channels(this)
        runCatching { Work.schedule(this) }
        if (Prefs.get(this).settings.value.onboarded) EnforcerService.start(this)
    }
}
