package com.greywolf.supplydrop

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Results of the install session (Android's confirm screen, success, failure). */
class SupplyDropInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == SupplyDrop.ACTION_STATUS && SupplyDrop.isInitialized) SupplyDrop.onInstallStatus(context, intent)
    }
}

/** Runs in the freshly installed version: clean up, say so, and bring the app back. */
class SupplyDropUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) SupplyDrop.onPackageReplaced(context)
    }
}
