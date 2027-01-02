package com.bailan.islandright.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Externally triggerable node for the SMS island test notification. */
class SmsTestTriggerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        SmsTestNotifier.triggerNow(context)
    }
}
