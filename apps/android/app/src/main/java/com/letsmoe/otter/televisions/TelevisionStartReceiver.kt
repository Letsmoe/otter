package com.letsmoe.otter.televisions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a start of the phone or an update of the app, gets it ready for the paired TVs again. */
class TelevisionStartReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        PairedTelevisions.startServiceIfNeeded()
    }
}
