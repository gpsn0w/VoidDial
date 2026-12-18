package com.gpsn0w.voiddial.ui

import android.app.Activity
import android.os.PowerManager

/** Turns the screen off while the phone is at your ear, like every normal dialer. */
class Proximity(activity: Activity) {
    private val lock: PowerManager.WakeLock? = runCatching {
        val pm = activity.getSystemService(PowerManager::class.java)
        if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
            pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "VoidDial:proximity").apply { setReferenceCounted(false) }
        else null
    }.getOrNull()

    fun set(on: Boolean) = runCatching {
        if (on) { if (lock?.isHeld == false) lock.acquire(4 * 60 * 60 * 1000L) }
        // wait until the phone leaves the ear, otherwise the screen flashes on against your cheek
        else if (lock?.isHeld == true) lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }
}
