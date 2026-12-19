package com.gpsn0w.voiddial.assist

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.gpsn0w.voiddial.call.CallManager
import com.gpsn0w.voiddial.core.Lang
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.FileOutputStream
import java.util.Locale

/**
 * Live call translation.
 *
 *  - LISTEN (default): what the caller says is recognised in their language, translated into yours
 *    and shown as subtitles.
 *  - TALK (you press "Speak"): what you say is recognised in your language, translated into theirs
 *    and spoken out loud; the caller hears it through your microphone.
 *
 * VoidDial captures the audio itself (as the phone app it may, during a call) and hands it to the
 * speech recogniser (Android 13+), because the recogniser's own microphone is often muted in a call.
 * It tries the call's downlink first (the caller only, no speaker needed); where the phone doesn't
 * allow that it uses the microphone with the loudspeaker on.
 * Recognition and translation run on the phone; nothing is sent anywhere by VoidDial.
 */
object LiveTranslate {
    data class Sub(val mine: Boolean, val original: String, val translated: String?)

    private const val TAG = "VDTranslate"
    private const val RATE = 16000
    private val main = Handler(Looper.getMainLooper())

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active
    private val _talking = MutableStateFlow(false)
    /** True while you speak (your language → theirs). */
    val talking: StateFlow<Boolean> = _talking
    private val _subs = MutableStateFlow<List<Sub>>(emptyList())
    val subs: StateFlow<List<Sub>> = _subs
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial
    private val _needsPack = MutableStateFlow(false)
    /** The phone can translate this pair, but the language pack isn't downloaded yet. */
    val needsPack: StateFlow<Boolean> = _needsPack
    private val _status = MutableStateFlow("")
    /** Short message for the user: what is happening or what is missing. */
    val status: StateFlow<String> = _status

    private var appCtx: Context? = null
    private var recognizer: SpeechRecognizer? = null
    /** Languages with no on-device model that the user lets the standard speech service handle. */
    private val cloudFor = HashSet<String>()
    private var onDevice = true
    private var session = 0

    // audio pump
    @Volatile private var record: AudioRecord? = null
    @Volatile private var pumpThread: Thread? = null
    @Volatile private var sink: FileOutputStream? = null
    @Volatile private var silentSource = false
    private var sourceIdx = 0
    private var speakerForced = false
    /** Android silenced our capture (stock Android 10+ in a call): let the speech service use the microphone itself. */
    @Volatile private var directMic = false

    fun mine(): Locale = if (Lang.bg) Locale.forLanguageTag("bg-BG") else Locale.US
    fun theirs(ctx: Context): Locale = Locale.forLanguageTag(Prefs(ctx).translateTheirs)

    /** The language pairs to translate. Same language on both sides makes no sense. */
    fun sameLanguage(ctx: Context) = mine().language == theirs(ctx).language

    /** Starts translating the current call. Returns an error to show, or null. */
    fun start(ctx: Context): String? {
        if (_active.value) return null
        if (Build.VERSION.SDK_INT < 33) return tr("Live translation needs Android 13 or newer.", "Преводът на живо иска Android 13 или по-нов.")
        if (CallManager.calls.value.isEmpty()) return tr("No call in progress.", "Няма разговор.")
        if (sameLanguage(ctx)) return tr("Pick the caller's language in Settings → Translation.", "Избери езика на отсрещния в Настройки → Превод.")
        appCtx = ctx.applicationContext
        MlTranslator.refresh()
        val a = mine().language; val b = theirs(ctx).language
        val s1 = CallTranslator.state(ctx, b, a); val s2 = CallTranslator.state(ctx, a, b)
        Log.i(TAG, "translation $b>$a=$s1 $a>$b=$s2")
        // Debug builds only: "adb shell setprop debug.vd.trforce 1" opens the panel without a translator (UI tests).
        val force = (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.vd.trforce") == "1"
        }.getOrDefault(false)
        if (force) Log.i(TAG, "forced (debug)")
        // Nothing ready yet: the panel still opens and offers the Translator app or the phone's pack.
        _needsPack.value = !s1.usable() || !s2.usable()
        VoiceAssistant.init(ctx)
        _subs.value = emptyList(); _partial.value = ""; _talking.value = false
        sourceIdx = 0; onDevice = true; cloudFor.clear(); directMic = false
        _active.value = true
        listen()
        return null
    }

    fun stop() {
        if (!_active.value) return
        _active.value = false; _talking.value = false
        session++
        main.post {
            runCatching { recognizer?.cancel(); recognizer?.destroy() }; recognizer = null
            stopPump()
            if (speakerForced) { runCatching { CallManager.setSpeaker(false) }; speakerForced = false }
            VoiceAssistant.stopSpeaking(); VoiceAssistant.restoreVolume()
            CallTranslator.release(appCtx)
            _partial.value = ""; _status.value = ""
        }
    }

    /** Press "Speak": you talk; press again (or pause) to send it. */
    fun toggleTalk() {
        if (!_active.value) return
        _talking.value = !_talking.value
        listen()
    }

    // ---------------------------------------------------------------------------- recognition
    private fun listen(): Boolean = main.post {
        val ctx = appCtx ?: return@post
        if (!_active.value) return@post
        val my = ++session
        runCatching { recognizer?.cancel() }
        val lang = if (_talking.value) mine() else theirs(ctx)
        if (!directMic && !startPump(ctx)) directMic = true
        if (directMic) {
            stopPump()
            // The caller is only heard by the microphone through the loudspeaker.
            if (!_talking.value && CallManager.audio.value?.route != android.telecom.CallAudioState.ROUTE_SPEAKER) {
                runCatching { CallManager.setSpeaker(true) }; speakerForced = true
            }
        }
        val pipe = if (directMic) null else ParcelFileDescriptor.createPipe()
        sink?.let { runCatching { it.close() } }
        sink = pipe?.let { FileOutputStream(it[1].fileDescriptor).also { _ -> keep = it[1] } }
        val wantDevice = lang.language !in cloudFor
        if (recognizer != null && onDevice != wantDevice) { runCatching { recognizer?.destroy() }; recognizer = null }
        onDevice = wantDevice
        if (recognizer == null) recognizer = create(ctx)
        val r = recognizer ?: run { _status.value = tr("No speech recognition on this phone.", "Няма разпознаване на говор на този телефон."); return@post }
        r.setRecognitionListener(listener(my))
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, onDevice)
        if (pipe != null) i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        runCatching { r.startListening(i) }.onFailure { Log.w(TAG, "start", it) }
        // The recogniser takes the read end a moment later (startListening is async): close the previous one only.
        runCatching { readEnd?.close() }; readEnd = pipe?.get(0)
        if (_status.value.isEmpty() || !_status.value.startsWith("!")) _status.value =
            if (_talking.value) tr("Speak ${name(mine().language)}…", "Говори на ${name(mine().language)}…")
            else tr("Listening to the caller…", "Слушам отсрещния…")
    }
    private var keep: ParcelFileDescriptor? = null
    private var readEnd: ParcelFileDescriptor? = null

    private fun create(ctx: Context): SpeechRecognizer? = runCatching {
        if (onDevice && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        else if (!onDevice && SpeechRecognizer.isRecognitionAvailable(ctx)) SpeechRecognizer.createSpeechRecognizer(ctx)
        else null
    }.getOrNull()

    private fun listener(my: Int) = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(r: Bundle?) {
            if (my != session) return
            _partial.value = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        }
        override fun onSegmentResults(r: Bundle) { if (my == session) heard(r) }
        override fun onEndOfSegmentedSession() { if (my == session) restart(150) }
        override fun onResults(r: Bundle?) { if (my == session) { r?.let { heard(it) }; restart(150) } }
        override fun onError(e: Int) {
            if (my != session) return
            Log.i(TAG, "recognizer error $e (onDevice=$onDevice)")
            _partial.value = ""
            when (e) {
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> missingLanguage()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> _status.value = tr("! Allow the microphone for VoidDial.", "! Разреши микрофона за VoidDial.")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                    main.post { runCatching { recognizer?.destroy() }; recognizer = null }; restart(600)
                }
                else -> restart(300)
            }
        }
    }

    /** The recogniser has no on-device model for this language. */
    private fun missingLanguage() {
        val ctx = appCtx ?: return
        val lang = if (_talking.value) mine() else theirs(ctx)
        if (lang.language !in cloudFor) {
            // Ask the phone to fetch the model (Android 13+), and use the standard service meanwhile if allowed.
            runCatching {
                recognizer?.triggerModelDownload(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.toLanguageTag()))
            }
            if (Prefs(ctx).translateCloudAsr) {
                cloudFor += lang.language
                main.post { listen() }
                return
            }
        }
        if (_talking.value) {
            _talking.value = false
            _status.value = tr("! This phone can't recognise ${name(lang.language)} speech — type it below instead.",
                "! Този телефон не разпознава говор на ${name(lang.language)} — напиши го отдолу.")
            main.post { listen() }
            return
        }
        _status.value = tr("! No offline speech model for ${name(lang.language)} yet. The phone is downloading it; or allow the standard speech service in Settings → Translation.",
            "! Още няма офлайн модел за ${name(lang.language)}. Телефонът го изтегля; или разреши стандартното разпознаване в Настройки → Превод.")
    }

    private fun restart(ms: Long): Boolean = main.postDelayed({ if (_active.value && !VoiceAssistant.speaking.value) listen() }, ms)

    private fun heard(r: Bundle) {
        val text = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
        _partial.value = ""
        if (text.isNotEmpty()) add(_talking.value, text)
    }

    /** Called while the pack is missing: clears the banner once the phone has it. */
    fun recheckPack() { val c = appCtx ?: return; if (packState(c).usable()) _needsPack.value = false }

    private fun CallTranslator.State.usable() = this == CallTranslator.State.READY

    /** You typed (or picked) something in your language: translate it and say it in theirs. */
    fun sayTyped(text: String) { if (_active.value && text.isNotBlank()) add(true, text.trim()) }

    private fun add(mineNow: Boolean, text: String) {
        val ctx = appCtx ?: return
        val from = if (mineNow) mine() else theirs(ctx)
        val to = if (mineNow) theirs(ctx) else mine()
        _subs.value = (_subs.value + Sub(mineNow, text, null)).takeLast(40)
        CallTranslator.translate(ctx, from.language, to.language, text) { out ->
            main.post {
                val list = _subs.value.toMutableList()
                val at = list.indexOfLast { it.original == text && it.mine == mineNow && it.translated == null }
                if (at >= 0) list[at] = list[at].copy(translated = out ?: when {
                    _needsPack.value -> tr("(download the language pack first)", "(първо изтегли езиковия пакет)")
                    else -> tr("(could not translate)", "(не се преведе)")
                })
                _subs.value = list
                if (out != null) _needsPack.value = false
                if (mineNow && out != null && _active.value) say(ctx, out, to)
            }
        }
    }

    /** Speaks your translated words; the recogniser is paused so it doesn't hear itself. */
    private fun say(ctx: Context, text: String, lang: Locale) {
        session++
        runCatching { recognizer?.cancel() }
        sink?.let { runCatching { it.close() } }; sink = null
        _talking.value = false
        _status.value = tr("Speaking ${name(lang.language)}…", "Изговарям на ${name(lang.language)}…")
        VoiceAssistant.speakIn(ctx, text, lang) { main.postDelayed({ if (_active.value) listen() }, 300) }
    }

    // ---------------------------------------------------------------------------- audio capture
    /** Sources to try for the caller's voice, then for yours. */
    private fun sources(talking: Boolean) = if (talking) listOf(MediaRecorder.AudioSource.VOICE_UPLINK, MediaRecorder.AudioSource.MIC)
        else listOf(MediaRecorder.AudioSource.VOICE_DOWNLINK, MediaRecorder.AudioSource.VOICE_CALL, MediaRecorder.AudioSource.MIC)

    private var pumpTalking: Boolean? = null

    @SuppressLint("MissingPermission")
    private fun startPump(ctx: Context): Boolean {
        val talking = _talking.value
        if (record != null && pumpTalking == talking && !silentSource) return true
        stopPump()
        if (pumpTalking != talking) sourceIdx = 0
        if (silentSource) { sourceIdx++; silentSource = false }
        val list = sources(talking)
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        while (sourceIdx < list.size) {
            val src = list[sourceIdx]
            val rec = runCatching { AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 4) }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED && runCatching { rec.startRecording() }.isSuccess
                && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                Log.i(TAG, "audio source $src (talking=$talking)")
                // The microphone only hears the caller through the loudspeaker.
                if (src == MediaRecorder.AudioSource.MIC && !talking && CallManager.audio.value?.route != android.telecom.CallAudioState.ROUTE_SPEAKER) {
                    runCatching { CallManager.setSpeaker(true) }; speakerForced = true
                }
                record = rec; pumpTalking = talking
                pumpThread = Thread({ pump(rec, src != MediaRecorder.AudioSource.MIC) }, "vd-translate").also { it.start() }
                return true
            }
            runCatching { rec?.release() }
            sourceIdx++
        }
        return false
    }

    private fun pump(rec: AudioRecord, mayBeSilent: Boolean) {
        val buf = ShortArray(1024); val bytes = ByteArray(2048)
        var read = 0L; var loud = 0; var checked = false
        while (record === rec) {
            val n = rec.read(buf, 0, buf.size)
            if (n <= 0) { if (n < 0) break; continue }
            if (!checked && read >= RATE / 2) {
                checked = true
                // Android doesn't fail the capture, it feeds zeros and says so here.
                if (runCatching { rec.activeRecordingConfiguration?.isClientSilenced }.getOrNull() == true) {
                    Log.i(TAG, "capture silenced by Android, the speech service listens itself")
                    directMic = true; main.post { listen() }; break
                }
            }
            if (!mayBeSilent) read += n
            if (mayBeSilent && read < RATE * 2) {
                for (k in 0 until n) if (buf[k] > 40 || buf[k] < -40) loud++
                read += n
                // Two seconds of pure zeros: the phone allowed the source but feeds nothing. Next one.
                if (read >= RATE * 2 && loud == 0) { silentSource = true; Log.i(TAG, "source silent, trying the next"); main.post { listen() }; break }
            }
            if (Log.isLoggable(TAG, Log.DEBUG)) { var pk = 0; for (k in 0 until n) pk = maxOf(pk, kotlin.math.abs(buf[k].toInt())); peak = maxOf(peak, pk)
                if (++frames % 32 == 0) { Log.d(TAG, "level $peak sink=${sink != null}"); peak = 0 } }
            if (VoiceAssistant.speaking.value) continue // never feed our own voice
            for (k in 0 until n) { bytes[2 * k] = (buf[k].toInt() and 0xff).toByte(); bytes[2 * k + 1] = (buf[k].toInt() shr 8).toByte() }
            val out = sink ?: continue
            runCatching { out.write(bytes, 0, n * 2) }.onFailure { if (sink === out) sink = null }
        }
    }

    private var peak = 0; private var frames = 0

    private fun stopPump() {
        val r = record; record = null
        runCatching { r?.stop() }; runCatching { r?.release() }
        runCatching { pumpThread?.join(300) }; pumpThread = null
        sink?.let { runCatching { it.close() } }; sink = null
        runCatching { keep?.close() }; keep = null
        runCatching { readEnd?.close() }; readEnd = null
        pumpTalking = null
    }

    /** The language pack for you ↔ the caller: the worse of the two directions (checked outside a call too). */
    fun packState(ctx: Context): CallTranslator.State {
        val a = mine().language; val b = theirs(ctx).language
        if (a == b) return CallTranslator.State.READY
        val s = listOf(CallTranslator.state(ctx, b, a), CallTranslator.state(ctx, a, b))
        return when {
            s.all { it == CallTranslator.State.READY } -> CallTranslator.State.READY
            CallTranslator.State.MISSING in s -> CallTranslator.State.MISSING
            CallTranslator.State.DOWNLOAD in s -> CallTranslator.State.DOWNLOAD
            else -> CallTranslator.State.DOWNLOADING
        }
    }

    fun name(lang: String): String = Locale.forLanguageTag(lang).getDisplayLanguage(mine()).replaceFirstChar { it.lowercase() }

    /** Languages offered for the caller. */
    val languages = listOf("en-US", "de-DE", "fr-FR", "es-ES", "it-IT", "ru-RU", "tr-TR", "el-GR", "ro-RO", "bg-BG")
}
