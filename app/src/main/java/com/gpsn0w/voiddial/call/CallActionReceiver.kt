package com.gpsn0w.voiddial.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallActionReceiver : BroadcastReceiver() {
    companion object {
        const val ANSWER = "com.gpsn0w.voiddial.ANSWER"
        const val DECLINE = "com.gpsn0w.voiddial.DECLINE"
        const val HANGUP = "com.gpsn0w.voiddial.HANGUP"
        const val CALL_BACK = "com.gpsn0w.voiddial.CALL_BACK"
        const val CLEAR_MISSED = "com.gpsn0w.voiddial.CLEAR_MISSED"
        const val REMIND = "com.gpsn0w.voiddial.REMIND"
        const val REMIND_FIRE = "com.gpsn0w.voiddial.REMIND_FIRE"

        /** Tells Telecom the missed calls were seen, so the count starts again from zero. */
        fun clearMissed(ctx: Context) {
            runCatching { ctx.getSystemService(android.telecom.TelecomManager::class.java).cancelMissedCallsNotification() }
            Notifications.missed(ctx, 0, null, null, null)
        }
    }

    override fun onReceive(ctx: Context, i: Intent) {
        when (i.action) {
            CALL_BACK -> {
                clearMissed(ctx)
                i.getIntExtra("nid", 0).takeIf { it != 0 }?.let { ctx.getSystemService(android.app.NotificationManager::class.java).cancel(it) }
                i.getStringExtra("n")?.let { com.gpsn0w.voiddial.ui.Phone.call(ctx, it) }; return
            }
            REMIND -> {
                val n = i.getStringExtra("n") ?: return
                val mins = com.gpsn0w.voiddial.core.Prefs(ctx).remindMin.takeIf { it > 0 } ?: 60
                clearMissed(ctx)
                // Inexact alarm: no special permission, may come a few minutes late. Nothing else is touched.
                val fire = android.app.PendingIntent.getBroadcast(ctx, 5000 + (n.hashCode() and 0xfff),
                    Intent(ctx, CallActionReceiver::class.java).setAction(REMIND_FIRE).putExtra("n", n),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                val am = ctx.getSystemService(android.app.AlarmManager::class.java)
                val at = System.currentTimeMillis() + mins * 60_000L
                // On time where the app may set exact alarms (it already may, for scheduled fake calls); else a 10-minute window.
                if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, fire)
                else am.setWindow(android.app.AlarmManager.RTC_WAKEUP, at, 10 * 60_000L, fire)
                android.widget.Toast.makeText(ctx, com.gpsn0w.voiddial.core.tr("I'll remind you in ${Notifications.remindText(mins)}", "Ще ти напомня след ${Notifications.remindText(mins)}"), android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            REMIND_FIRE -> {
                val n = i.getStringExtra("n") ?: return
                Notifications.reminder(ctx, n, MissedCallReceiver.labelFor(ctx, n)); return
            }
            CLEAR_MISSED -> { clearMissed(ctx); return }
        }
        // Answer/decline act on the ringing call, not on a call already in progress (call waiting).
        val all = CallManager.calls.value
        val c = (if (i.action == HANGUP) all.firstOrNull { it.state != android.telecom.Call.STATE_RINGING && it.state != android.telecom.Call.STATE_HOLDING }
            else all.firstOrNull { it.state == android.telecom.Call.STATE_RINGING })?.call
            ?: CallManager.primary?.call ?: return
        when (i.action) {
            ANSWER -> {
                CallManager.answer(c)
                ctx.startActivity(Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            DECLINE, HANGUP -> CallManager.hangup(c)
        }
    }
}
