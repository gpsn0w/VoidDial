package com.gpsn0w.voiddial.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallActionReceiver : BroadcastReceiver() {
    companion object {
        const val ANSWER = "com.gpsn0w.voiddial.ANSWER"
        const val DECLINE = "com.gpsn0w.voiddial.DECLINE"
        const val HANGUP = "com.gpsn0w.voiddial.HANGUP"
    }

    override fun onReceive(ctx: Context, i: Intent) {
        val c = CallManager.primary?.call ?: return
        when (i.action) {
            ANSWER -> {
                CallManager.answer(c)
                ctx.startActivity(Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            DECLINE, HANGUP -> CallManager.hangup(c)
        }
    }
}
