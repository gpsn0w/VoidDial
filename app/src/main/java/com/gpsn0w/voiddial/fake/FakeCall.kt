package com.gpsn0w.voiddial.fake

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.gpsn0w.voiddial.R
import com.gpsn0w.voiddial.call.Notifications

/** Schedules a convincing fake incoming call — an exit excuse from any situation. */
object FakeCall {
    const val EXTRA_NAME = "name"
    const val EXTRA_NUMBER = "number"

    private fun pi(ctx: Context, name: String, number: String) = PendingIntent.getBroadcast(
        ctx, 77,
        Intent(ctx, FakeCallReceiver::class.java).putExtra(EXTRA_NAME, name).putExtra(EXTRA_NUMBER, number),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(ctx: Context, name: String, number: String, delaySec: Int) {
        if (delaySec <= 0) { launch(ctx, name, number); return }
        val am = ctx.getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + delaySec * 1000L
        val op = pi(ctx, name, number)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, op)
        else am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, op)
    }

    fun cancel(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx, "", ""))

    fun activityIntent(ctx: Context, name: String, number: String) =
        Intent(ctx, FakeCallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_NAME, name).putExtra(EXTRA_NUMBER, number)

    fun launch(ctx: Context, name: String, number: String) {
        Notifications.ensure(ctx)
        val full = PendingIntent.getActivity(
            ctx, 78, activityIntent(ctx, name, number),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val person = Person.Builder().setName(name.ifBlank { number }).setImportant(true).build()
        val n = NotificationCompat.Builder(ctx, Notifications.CH_FAKE)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setAutoCancel(true)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, full, full))
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(Notifications.ID_FAKE, n) }
        runCatching { ctx.startActivity(activityIntent(ctx, name, number)) }
    }
}

class FakeCallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) =
        FakeCall.launch(ctx, i.getStringExtra(FakeCall.EXTRA_NAME) ?: "", i.getStringExtra(FakeCall.EXTRA_NUMBER) ?: "")
}
