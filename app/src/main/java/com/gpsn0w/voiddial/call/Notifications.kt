package com.gpsn0w.voiddial.call

import com.gpsn0w.voiddial.core.tr
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.gpsn0w.voiddial.R

object Notifications {
    const val CH_INCOMING = "incoming"
    const val CH_ONGOING = "ongoing"
    const val CH_FAKE = "fake"
    const val ID_INCOMING = 41
    const val ID_ONGOING = 42
    const val ID_RECORDER = 43
    const val ID_FAKE = 44

    fun ensure(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_INCOMING, tr("Incoming calls", "Входящи обаждания"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CH_ONGOING, tr("Ongoing call", "Текущ разговор"), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_FAKE, tr("Scheduled calls", "Насрочени обаждания"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
        ))
    }

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun inCallIntent(ctx: Context) = PendingIntent.getActivity(
        ctx, 1, Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags()
    )

    private fun action(ctx: Context, a: String, rc: Int) = PendingIntent.getBroadcast(
        ctx, rc, Intent(ctx, CallActionReceiver::class.java).setAction(a), flags()
    )

    fun incoming(ctx: Context, label: String) {
        ensure(ctx)
        val person = Person.Builder().setName(label).setImportant(true).build()
        val n = NotificationCompat.Builder(ctx, CH_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(inCallIntent(ctx), true)
            .setContentIntent(inCallIntent(ctx))
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(
                person, action(ctx, CallActionReceiver.DECLINE, 11), action(ctx, CallActionReceiver.ANSWER, 12)))
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID_INCOMING, n) }
    }

    fun ongoing(ctx: Context, label: String) {
        ensure(ctx)
        val n = NotificationCompat.Builder(ctx, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentTitle(label)
            .setContentText(tr("Ongoing call", "Текущ разговор"))
            .setContentIntent(inCallIntent(ctx))
            .addAction(0, tr("Hang up", "Затвори"), action(ctx, CallActionReceiver.HANGUP, 13))
            .build()
    }

    fun screening(ctx: Context, label: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancel(ID_INCOMING)
        runCatching { nm.notify(ID_ONGOING, screeningNotification(ctx, label)) }
    }

    fun screeningNotification(ctx: Context, label: String): android.app.Notification {
        ensure(ctx)
        return NotificationCompat.Builder(ctx, CH_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setContentTitle(tr("Assistant is answering", "Асистентът отговаря"))
            .setContentText(label + " · " + tr("tap to see what they say", "докосни, за да видиш какво казва"))
            .setContentIntent(inCallIntent(ctx))
            .setFullScreenIntent(inCallIntent(ctx), true)
            .addAction(0, tr("Hang up", "Затвори"), action(ctx, CallActionReceiver.HANGUP, 13))
            .build()
    }

    fun clearCall(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancel(ID_INCOMING); nm.cancel(ID_ONGOING)
    }
}
