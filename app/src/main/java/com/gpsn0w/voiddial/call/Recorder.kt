package com.gpsn0w.voiddial.call

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import java.io.File

/**
 * Call recorder. Tries the true two-way VOICE_CALL source first (works on ROMs / devices that
 * allow it), then falls back to the microphone. On the fallback it can switch on the speaker so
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

    val active get() = mr != null

    @Suppress("DEPRECATION")
    fun start(number: String): Boolean {
        if (mr != null) return true
        this.number = number
        val f = File(ctx.cacheDir, "rec-${System.nanoTime()}.m4a")
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
        )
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
                return true
            } catch (_: Exception) {
                runCatching { r.reset(); r.release() }
                f.delete()
            }
        }
        return false
    }

    fun stop() {
        val r = mr ?: return
        mr = null
        runCatching { r.stop() }
        runCatching { r.release() }
        if (forcedSpeaker) { CallManager.setSpeaker(false); forcedSpeaker = false }
        val f = tmp ?: return
        tmp = null
        val dur = (System.currentTimeMillis() - start) / 1000
        Thread {
            if (f.length() > 0) Vault(ctx).storeRecording(f, number, start, dur) else f.delete()
        }.start()
    }
}
