package com.gpsn0w.voiddial.call

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import java.io.File

/**
 * Call recorder. Tries the true two-way VOICE_CALL source first and keeps it when the phone really
 * feeds sound (system dialers, ROMs that allow the default dialer). Otherwise the microphone, with the
 * speaker on so the far end is heard; if Android silences that too, the user is told.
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

    /**
     * VOICE_CALL (both sides, straight from the call) first: stock Android feeds it silence to normal apps,
     * but some phones/ROMs let the default dialer have it. If it turns out silent, the microphone takes over.
     * VOICE_COMMUNICATION is skipped: its echo cancellation erases the caller coming from the speaker.
     */
    private val sources = intArrayOf(MediaRecorder.AudioSource.VOICE_CALL, MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION)

    fun start(number: String): Boolean {
        if (mr != null) return true
        this.number = number
        return startFrom(0)
    }

    @Suppress("DEPRECATION")
    private fun startFrom(first: Int): Boolean {
        for (idx in first until sources.size) {
            val src = sources[idx]
            val f = File(ctx.cacheDir, "rec-${System.nanoTime()}.m4a")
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
                runCatching { r.maxAmplitude } // resets the peak counter
                mr = r; tmp = f; usedSource = src; start = System.currentTimeMillis()
                if (src == MediaRecorder.AudioSource.VOICE_CALL) watchCallSource(r, idx)
                else {
                    if (Prefs(ctx).speakerFallback) {
                        val am = ctx.getSystemService(AudioManager::class.java)
                        prevSpeaker = am.isSpeakerphoneOn
                        if (!prevSpeaker) { CallManager.setSpeaker(true); forcedSpeaker = true }
                    }
                    watchSilence(r)
                }
                return true
            } catch (_: Exception) {
                runCatching { r.reset(); r.release() }
                f.delete()
            }
        }
        return false
    }

    /** VOICE_CALL opened: keep it only if Android really feeds sound (not silenced, not pure zeros). */
    private fun watchCallSource(r: MediaRecorder, idx: Int) {
        main.postDelayed({
            if (mr !== r) return@postDelayed
            val silenced = Build.VERSION.SDK_INT >= 29 &&
                runCatching { r.activeRecordingConfiguration?.isClientSilenced }.getOrNull() == true
            val amp = runCatching { r.maxAmplitude }.getOrDefault(0)
            if (!silenced && amp > 0) { Prefs(ctx).recBlocked = false; return@postDelayed }
            // Silent: throw this attempt away and record from the microphone instead.
            mr = null
            runCatching { r.stop() }; runCatching { r.release() }
            tmp?.delete(); tmp = null
            if (!startFrom(idx + 1)) onBlocked?.invoke()
        }, 2000)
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
