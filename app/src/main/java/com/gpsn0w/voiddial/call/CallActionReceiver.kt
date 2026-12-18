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

        /** Tells Telecom the missed calls were seen, so the count starts again from zero. */
        fun clearMissed(ctx: Context) {
            runCatching { ctx.getSystemService(android.telecom.TelecomManager::class.java).cancelMissedCallsNotification() }
            Notifications.missed(ctx, 0, null, null, null)
        }
    }

    override fun onReceive(ctx: Context, i: Intent) {
        when (i.action) {
            CALL_BACK -> { clearMissed(ctx); i.getStringExtra("n")?.let { com.gpsn0w.voiddial.ui.Phone.call(ctx, it) }; return }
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
