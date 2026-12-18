package com.gpsn0w.voiddial.call

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import com.gpsn0w.voiddial.core.Session
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr

/**
 * The default dialer is responsible for the missed-call notification: Telecom sends this broadcast
 * (with the count and the last number) instead of showing its own.
 */
class MissedCallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = i.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        val number = i.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER).orEmpty()
        val vault = Vault(ctx)
        // Private contacts: never their number on the lock screen, the name only while unlocked.
        val label = when {
            number.isBlank() -> tr("Hidden number", "Скрит номер")
            vault.isVaultNumber(number) -> (if (Session.isReal) vault.nameFor(number) else null) ?: tr("Private contact", "Личен контакт")
            else -> com.gpsn0w.voiddial.ui.Phone.contactName(ctx, number) ?: number
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val callBack = if (number.isBlank()) null else PendingIntent.getBroadcast(ctx, 47,
            Intent(ctx, CallActionReceiver::class.java).setAction(CallActionReceiver.CALL_BACK).putExtra("n", number), flags)
        val clear = PendingIntent.getBroadcast(ctx, 48, Intent(ctx, CallActionReceiver::class.java).setAction(CallActionReceiver.CLEAR_MISSED), flags)
        Notifications.missed(ctx, count, label, callBack, clear)
    }
}
