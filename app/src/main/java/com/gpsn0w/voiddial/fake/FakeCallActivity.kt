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
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import com.gpsn0w.voiddial.assist.VoiceAssistant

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
        com.gpsn0w.voiddial.call.CallManager.fakeCallActive = true
        val proximity = com.gpsn0w.voiddial.ui.Proximity(this).also { prox = it }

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
                    onAnswer = { stopRinging(); answeredAt = System.currentTimeMillis(); startVoice() },
                    onDecline = { stopRinging(); finishAndRemoveTask() },
                    onMute = { controls = controls.copy(muted = !controls.muted) },
                    onSpeaker = { controls = controls.copy(speaker = !controls.speaker); route(controls.speaker) },
                    onHold = { controls = controls.copy(held = !controls.held) },
                )
                LaunchedEffect(answeredAt, controls.speaker) { proximity.set(answeredAt != 0L && !controls.speaker) }
            }
        }
    }

    // ------------------------------------------------------------------ the caller's "voice"
    private var player: android.media.MediaPlayer? = null
    private var voiceJob: kotlinx.coroutines.Job? = null

    /** Earpiece like a real call; loudspeaker when the speaker button is on. */
    private fun route(speaker: Boolean) = runCatching {
        val am = getSystemService(android.media.AudioManager::class.java)
        am.mode = android.media.AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= 31) {
            val type = if (speaker) android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            am.availableCommunicationDevices.firstOrNull { it.type == type }?.let { am.setCommunicationDevice(it) }
        } else @Suppress("DEPRECATION") { am.isSpeakerphoneOn = speaker }
    }

    private fun startVoice() {
        val p = com.gpsn0w.voiddial.core.Prefs(this)
        route(false)
        voiceJob = lifecycleScope.launch {
            delay(1200) // like the other side taking a breath
            when (p.fakeVoice) {
                1 -> {
                    val lines = p.fakeVoiceText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    VoiceAssistant.fakeCallAudio = true
                    for (line in lines) {
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { c ->
                            VoiceAssistant.speak(this@FakeCallActivity, line, then = { if (c.isActive) c.resumeWith(Result.success(Unit)) }, log = false)
                        }
                        delay(2500) // pause as if you answered
                    }
                }
                2 -> {
                    val f = java.io.File(noBackupFilesDir, "fake_voice.audio")
                    if (f.exists()) runCatching {
                        player = android.media.MediaPlayer().apply {
                            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            setDataSource(f.path); prepare(); start()
                        }
                    }
                }
            }
        }
    }

    private fun stopVoice() {
        voiceJob?.cancel(); voiceJob = null
        if (VoiceAssistant.fakeCallAudio) { VoiceAssistant.stopSpeaking(); VoiceAssistant.fakeCallAudio = false }
        player?.let { runCatching { it.stop() }; it.release() }; player = null
        runCatching {
            val am = getSystemService(android.media.AudioManager::class.java)
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            am.mode = android.media.AudioManager.MODE_NORMAL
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

    private var prox: com.gpsn0w.voiddial.ui.Proximity? = null
    override fun onDestroy() {
        com.gpsn0w.voiddial.call.CallManager.fakeCallActive = false
        com.gpsn0w.voiddial.call.CallManager.callEnded()
        prox?.set(false); stopRinging(); stopVoice(); super.onDestroy()
    }
}
