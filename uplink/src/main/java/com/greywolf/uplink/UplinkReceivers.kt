package com.greywolf.uplink

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Results of the install session (Android's confirm screen, success, failure). */
class UplinkInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Uplink.ACTION_STATUS && Uplink.isInitialized) Uplink.onInstallStatus(context, intent)
    }
}

/** Runs in the freshly installed version: clean up, say so, and bring the app back. */
class UplinkUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Uplink.onPackageReplaced(context)
    }
}
