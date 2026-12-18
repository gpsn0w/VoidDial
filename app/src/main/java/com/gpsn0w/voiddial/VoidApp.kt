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
        keepPowerButtonFromHangingUp(this)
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
        /**
         * The power button must only turn the screen off during a call, never hang up. Android lets no
         * app catch that key, so VoidDial keeps the system setting at "screen off". Needs a one-time
         * `adb shell pm grant com.gpsn0w.voiddial android.permission.WRITE_SECURE_SETTINGS`.
         */
        fun keepPowerButtonFromHangingUp(c: Context) {
            runCatching {
                val key = "incall_power_button_behavior" // Settings.Secure.INCALL_POWER_BUTTON_BEHAVIOR
                if (android.provider.Settings.Secure.getInt(c.contentResolver, key, 1) != 1)
                    android.provider.Settings.Secure.putInt(c.contentResolver, key, 1) // 1 = screen off, 2 = hang up
            }
        }

        fun canGuardPowerButton(c: Context) =
            c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED

        fun lockNow(c: Context) {
            Session.lock()
            Vault(c).clearPlaybackCache()
        }
    }
}
