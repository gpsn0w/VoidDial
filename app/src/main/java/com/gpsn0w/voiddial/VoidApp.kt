package com.gpsn0w.voiddial

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.gpsn0w.voiddial.call.CallManager
import com.gpsn0w.voiddial.call.Notifications
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Session
import com.gpsn0w.voiddial.core.Vault

class VoidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.gpsn0w.voiddial.core.Lang.init(this)
        Notifications.ensure(this)
        com.gpsn0w.voiddial.assist.MlTranslator.refresh() // which translator languages are on the phone
        // Leftover plaintext from a crash mid-call never survives a restart.
        if (CallManager.calls.value.isEmpty()) Vault(this).clearPlaybackCache(includeRecordingTemp = true)

        androidx.core.content.ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // Not during a call: the proximity sensor turns the screen off at your ear.
                if (Prefs(c).lockOnScreenOff && Session.mode.value != com.gpsn0w.voiddial.core.Mode.LOCKED && !CallManager.busy) lockNow(c)
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    companion object {
        fun lockNow(c: Context) {
            Session.lock()
            Vault(c).clearPlaybackCache()
        }
    }
}
