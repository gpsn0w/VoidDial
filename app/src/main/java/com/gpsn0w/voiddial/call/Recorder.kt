package com.gpsn0w.voiddial.call

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import java.io.File

/**
 * Call recorder. Uses the true two-way VOICE_CALL source only where the phone really allows it
 * (CAPTURE_AUDIO_OUTPUT), otherwise the microphone. On the fallback it can switch on the speaker so
 * the far end is captured acoustically — the only no-root option on stock Android 10+.
 * The plaintext temp file lives in the private cache only for the duration of the call, then it
 * is sealed into the vault and overwritten.
 */
class Recorder(private val ctx: Context) {
    private var mr: MediaRecorder? = null
    private var tmp: File? = null
    private var number = ""
    private var start = 0L
    private var forcedSpeaker = false
    private var prevSpeaker = false
    var usedSource = -1; private set
    /** Called on the main thread when Android hands us a silenced microphone (stock Android 10+ during a call). */
    var onBlocked: (() -> Unit)? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    val active get() = mr != null

    @Suppress("DEPRECATION")
    fun start(number: String): Boolean {
        if (mr != null) return true
        this.number = number
        val f = File(ctx.cacheDir, "rec-${System.nanoTime()}.m4a")
        // VOICE_CALL only gives sound to apps holding CAPTURE_AUDIO_OUTPUT (system/ROM apps). On a stock
        // phone it opens fine but records pure silence, so it is used only when really allowed.
        // VOICE_COMMUNICATION is skipped: its echo cancellation erases the caller coming from the speaker.
        val canCall = ctx.checkSelfPermission("android.permission.CAPTURE_AUDIO_OUTPUT") == android.content.pm.PackageManager.PERMISSION_GRANTED
        val sources = if (canCall) intArrayOf(MediaRecorder.AudioSource.VOICE_CALL, MediaRecorder.AudioSource.MIC)
            else intArrayOf(MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION)
        for (src in sources) {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            try {
                r.setAudioSource(src)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(64_000)
                r.setAudioSamplingRate(32_000)
                r.setOutputFile(f.absolutePath)
                r.prepare()
                r.start()
                mr = r; tmp = f; usedSource = src; start = System.currentTimeMillis()
                if (src != MediaRecorder.AudioSource.VOICE_CALL && Prefs(ctx).speakerFallback) {
                    val am = ctx.getSystemService(AudioManager::class.java)
                    prevSpeaker = am.isSpeakerphoneOn
                    if (!prevSpeaker) { CallManager.setSpeaker(true); forcedSpeaker = true }
                }
                watchSilence(r)
                return true
            } catch (_: Exception) {
                runCatching { r.reset(); r.release() }
                f.delete()
            }
        }
        return false
    }

    /** Android does not fail the recording, it just feeds zeros: ask it whether this client is silenced. */
    private fun watchSilence(r: MediaRecorder) {
        if (Build.VERSION.SDK_INT < 29) return
        for (delay in longArrayOf(700, 2500)) main.postDelayed({
            if (mr !== r) return@postDelayed
            val silenced = runCatching { r.activeRecordingConfiguration?.isClientSilenced }.getOrNull() ?: return@postDelayed
            if (silenced) { Prefs(ctx).recBlocked = true; onBlocked?.invoke() }
            else if (delay == 2500L) Prefs(ctx).recBlocked = false
        }, delay)
    }

    /** Stops; with [keep] false the capture is thrown away (nothing useful in it). */
    fun stop(keep: Boolean = true) {
        main.removeCallbacksAndMessages(null)
        val r = mr ?: return
        mr = null
        runCatching { r.stop() }
        runCatching { r.release() }
        if (forcedSpeaker) { CallManager.setSpeaker(false); forcedSpeaker = false }
        val f = tmp ?: return
        tmp = null
        if (!keep) { f.delete(); return }
        val dur = (System.currentTimeMillis() - start) / 1000
        Thread {
            if (f.length() > 0) Vault(ctx).storeRecording(f, number, start, dur) else f.delete()
        }.start()
    }
}
