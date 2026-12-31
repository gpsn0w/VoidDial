package com.gpsn0w.voiddial.call

import com.gpsn0w.voiddial.core.tr
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.gpsn0w.voiddial.R

/** Foreground service (type microphone) that owns the recorder, so capture survives screen-off. */
class RecorderService : Service() {
    private var recorder: Recorder? = null

    companion object {
        private const val EXTRA_NUMBER = "n"
        private const val ACTION_STOP = "stop"
        fun start(ctx: Context, number: String) = runCatching {
            ctx.startForegroundService(Intent(ctx, RecorderService::class.java).putExtra(EXTRA_NUMBER, number))
        }.isSuccess
        fun stop(ctx: Context) {
            if (CallManager.recording.value)
                runCatching { ctx.startService(Intent(ctx, RecorderService::class.java).setAction(ACTION_STOP)) }
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { finish(); return START_NOT_STICKY }
        Notifications.ensure(this)
        val n = NotificationCompat.Builder(this, Notifications.CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(tr("Call in progress", "Разговор в ход"))
            .setContentText(tr("Recording, encrypted", "Записва се, криптирано"))
            .setOngoing(true)
            .setContentIntent(Notifications.inCallIntent(this))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        runCatching { ServiceCompat.startForeground(this, Notifications.ID_RECORDER, n, type) }
            .onFailure { stopSelf(); return START_NOT_STICKY }
        if (recorder == null) {
            val r = Recorder(this)
            r.onBlocked = {
                recorder?.stop(keep = false); recorder = null
                android.widget.Toast.makeText(this, tr("Android blocks call recording on this phone — nothing was recorded.",
                    "Android блокира записа на разговори на този телефон — нищо не е записано."), android.widget.Toast.LENGTH_LONG).show()
                finish()
            }
            if (r.start(intent?.getStringExtra(EXTRA_NUMBER) ?: "")) {
                recorder = r; CallManager.setRecording(true)
            } else { finish() }
        }
        return START_NOT_STICKY
    }

    private fun finish() {
        recorder?.stop(); recorder = null
        CallManager.setRecording(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { recorder?.stop(); recorder = null; CallManager.setRecording(false); super.onDestroy() }
}
