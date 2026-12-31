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

    /** Incoming call. Posted by the InCallService as its foreground notification, which Android
     *  requires for a call-style notification to show reliably (heads-up + full screen). */
    fun incomingNotification(ctx: Context, label: String): android.app.Notification {
        ensure(ctx)
        val person = Person.Builder().setName(label).setImportant(true).build()
        return NotificationCompat.Builder(ctx, CH_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setColor(0xFF3DDC97.toInt())
            .setFullScreenIntent(inCallIntent(ctx), true)
            .setContentIntent(inCallIntent(ctx))
            .setContentTitle(label)
            .setContentText(tr("Incoming call", "Входящо обаждане"))
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(
                person, action(ctx, CallActionReceiver.DECLINE, 11), action(ctx, CallActionReceiver.ANSWER, 12)))
            .build()
    }

    /** Ongoing call: chronometer, tap to return to the call, hang up. */
    fun ongoingNotification(ctx: Context, label: String, since: Long): android.app.Notification {
        ensure(ctx)
        val person = Person.Builder().setName(label).setImportant(true).build()
        return NotificationCompat.Builder(ctx, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setColor(0xFF3DDC97.toInt())
            .setWhen(since).setShowWhen(true).setUsesChronometer(since > 0)
            .setContentTitle(label)
            .setContentText(tr("Ongoing call", "Текущ разговор"))
            .setContentIntent(inCallIntent(ctx))
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(person, action(ctx, CallActionReceiver.HANGUP, 13)))
            .build()
    }

    // ------------------------------------------------------------------ missed calls
    const val CH_MISSED = "missed"
    const val ID_MISSED = 45

    fun missed(ctx: Context, count: Int, label: String?, callBack: PendingIntent?, clear: PendingIntent?, remind: PendingIntent? = null, remindMin: Int = 0) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (count <= 0) { nm.cancel(ID_MISSED); return }
        nm.createNotificationChannel(NotificationChannel(CH_MISSED, tr("Missed calls", "Пропуснати обаждания"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 46,
            Intent(ctx, com.gpsn0w.voiddial.ui.MainActivity::class.java).setAction(ACTION_SHOW_RECENTS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags())
        val b = NotificationCompat.Builder(ctx, CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat_missed)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setColor(0xFFEF4444.toInt())
            .setAutoCancel(true)
            .setContentTitle(if (count == 1) tr("Missed call", "Пропуснато обаждане") else tr("$count missed calls", "$count пропуснати обаждания"))
            .setContentText(if (count == 1) label ?: tr("Unknown", "Неизвестен") else label?.let { tr("Last: $it", "Последно: $it") } ?: tr("Tap to see who called", "Докосни, за да видиш кой е звънял"))
            .setContentIntent(open)
            .setNumber(count)
        clear?.let { b.setDeleteIntent(it) }
        if (count == 1 && callBack != null) b.addAction(0, tr("Call back", "Обади се"), callBack)
        if (count == 1 && remind != null) b.addAction(0, tr("Remind me in ${remindText(remindMin)}", "Напомни след ${remindText(remindMin)}"), remind)
        runCatching { nm.notify(ID_MISSED, b.build()) }
    }
    const val ACTION_SHOW_RECENTS = "com.gpsn0w.voiddial.SHOW_RECENTS"

    fun remindText(min: Int) = when {
        min >= 60 && min % 60 == 0 -> if (min == 60) tr("1 hour", "1 час") else tr("${min / 60} hours", "${min / 60} часа")
        else -> tr("$min min", "$min мин")
    }

    // ------------------------------------------------------------------ call-back reminders
    const val CH_REMIND = "remind"

    /** "Call X back": shown when a reminder set from a missed call is due. */
    fun reminder(ctx: Context, number: String, label: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, tr("Call-back reminders", "Напомняния за обаждане"), NotificationManager.IMPORTANCE_DEFAULT))
        val id = 5000 + (number.hashCode() and 0xfff)
        val call = PendingIntent.getBroadcast(ctx, id,
            Intent(ctx, CallActionReceiver::class.java).setAction(CallActionReceiver.CALL_BACK).putExtra("n", number).putExtra("nid", id), flags())
        val open = PendingIntent.getActivity(ctx, 46,
            Intent(ctx, com.gpsn0w.voiddial.ui.MainActivity::class.java).setAction(ACTION_SHOW_RECENTS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags())
        val b = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setColor(0xFF3DDC97.toInt())
            .setAutoCancel(true)
            .setContentTitle(tr("Call back $label", "Обади се на $label"))
            .setContentText(tr("You asked to be reminded about a missed call", "Помоли да ти напомня за пропуснато обаждане"))
            .setContentIntent(open)
            .addAction(0, tr("Call", "Обади се"), call)
        runCatching { nm.notify(id, b.build()) }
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
