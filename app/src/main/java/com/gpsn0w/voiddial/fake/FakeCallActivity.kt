package com.gpsn0w.voiddial.fake

import com.gpsn0w.voiddial.core.tr
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gpsn0w.voiddial.call.Notifications
import com.gpsn0w.voiddial.ui.CallControls
import com.gpsn0w.voiddial.ui.CallScreen
import com.gpsn0w.voiddial.ui.VoidTheme
import com.gpsn0w.voiddial.ui.fmtDuration
import com.gpsn0w.voiddial.ui.harden
import kotlinx.coroutines.delay

/** Visually identical to a real incoming call in VoidDial. Nothing touches the telephony stack. */
class FakeCallActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        harden()
        getSystemService(NotificationManager::class.java).cancel(Notifications.ID_FAKE)
        val name = intent.getStringExtra(FakeCall.EXTRA_NAME).orEmpty()
        val number = intent.getStringExtra(FakeCall.EXTRA_NUMBER).orEmpty()
        startRinging()

        setContent {
            VoidTheme {
                var answeredAt by remember { mutableLongStateOf(0L) }
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                var controls by remember { mutableStateOf(CallControls(canRecord = false)) }
                LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
                LaunchedEffect(answeredAt) { if (answeredAt == 0L) { delay(45_000); stopRinging(); finishAndRemoveTask() } }

                CallScreen(
                    title = name.ifBlank { number.ifBlank { tr("Unknown", "Неизвестен") } },
                    subtitle = if (name.isNotBlank()) number else null,
                    status = if (answeredAt == 0L) tr("Incoming call", "Входящо обаждане") else fmtDuration((now - answeredAt) / 1000),
                    isPrivate = false,
                    ringing = answeredAt == 0L,
                    controls = controls,
                    onAnswer = { stopRinging(); answeredAt = System.currentTimeMillis() },
                    onDecline = { stopRinging(); finishAndRemoveTask() },
                    onMute = { controls = controls.copy(muted = !controls.muted) },
                    onSpeaker = { controls = controls.copy(speaker = !controls.speaker) },
                    onHold = { controls = controls.copy(held = !controls.held) },
                )
            }
        }
    }

    private fun startRinging() {
        runCatching {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }
        runCatching {
            vibrator = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 700), 0))
        }
    }

    private fun stopRinging() {
        getSystemService(NotificationManager::class.java).cancel(Notifications.ID_FAKE)
        runCatching { ringtone?.stop() }; ringtone = null
        runCatching { vibrator?.cancel() }
    }

    override fun onDestroy() { stopRinging(); super.onDestroy() }
}
