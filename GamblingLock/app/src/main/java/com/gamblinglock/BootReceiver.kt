package com.gamblinglock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Lock.checkExpiry(context)
        Lock.enforce(context)
        Lock.schedule(context)
    }
}
