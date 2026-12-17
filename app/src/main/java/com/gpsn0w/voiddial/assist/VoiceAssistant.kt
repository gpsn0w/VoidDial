package com.gpsn0w.voiddial.assist

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.gpsn0w.voiddial.core.Lang
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

data class Line(val fromCaller: Boolean, val text: String, val time: Long = System.currentTimeMillis())

/**
 * Voice assistant for calls.
 *
 *  - SPEAK: text is synthesised with the phone's TTS engine (Google, or Piper voices through
 *    SherpaTTS) and played on the loudspeaker. Stock Android gives apps no way to inject audio
 *    into the call uplink, so the microphone picks the voice up acoustically — your own voice
 *    is never heard as long as you stay silent.
 *  - LISTEN: on-device speech recognition only (Android 12+). The cloud recognizer is never
 *    used, so nothing the caller says leaves the phone.
 */
object VoiceAssistant {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var appCtx: Context? = null
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var afterSpeak: (() -> Unit)? = null

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking
    private val _transcript = MutableStateFlow<List<Line>>(emptyList())
    val transcript: StateFlow<List<Line>> = _transcript
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial
    private val _hearing = MutableStateFlow(false)
    val hearing: StateFlow<Boolean> = _hearing

    fun init(ctx: Context) {
        if (tts != null) return
        appCtx = ctx.applicationContext
        tts = TextToSpeech(ctx.applicationContext) { st ->
            _ready.value = st == TextToSpeech.SUCCESS
            if (_ready.value) { applyVoice(ctx); main.post { pump() } }
        }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { main.post { play(id) } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { fileFor(id)?.delete(); next() } }
            })
        }
    }

    // Speech is synthesised to a temp file and played by VoidDial itself: newer Android
    // versions mute audio from the TTS engine's own (background) process.
    private val queue = ArrayDeque<String>()
    private var player: MediaPlayer? = null
    private var seq = 0L
    private fun cacheDir() = appCtx?.let { File(it.noBackupFilesDir, "tts").apply { mkdirs() } }
    private fun fileFor(id: String?) = id?.let { cacheDir()?.let { d -> File(d, "$it.wav") } }

    private fun pump() {
        if (player != null || synthBusy) return
        val text = queue.removeFirstOrNull() ?: return finished()
        val f = fileFor("u" + (seq++)) ?: return
        synthBusy = true
        if (tts?.synthesizeToFile(text, Bundle(), f, f.nameWithoutExtension) != TextToSpeech.SUCCESS) { synthBusy = false; f.delete(); pump() }
    }
    private var synthBusy = false

    private fun play(id: String?) {
        synthBusy = false
        val f = fileFor(id) ?: return next()
        val mp = MediaPlayer()
        runCatching {
            // During a call Android mutes USAGE_MEDIA players, so speak on the call's own stream
            // (follows the call route, i.e. the loudspeaker the microphone picks up).
            val inCall = com.gpsn0w.voiddial.call.CallManager.calls.value.isNotEmpty()
            mp.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(if (inCall) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            if (inCall) appCtx?.getSystemService(android.media.AudioManager::class.java)?.let { am ->
                // Make sure the call stream isn't near-silent.
                val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_VOICE_CALL)
                if (am.getStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL) < max * 3 / 4)
                    runCatching { am.setStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL, max * 3 / 4, 0) }
            }
            mp.setDataSource(f.path); mp.prepare()
            mp.setOnCompletionListener { it.release(); player = null; f.delete(); next() }
            player = mp; mp.start()
        }.onFailure { mp.release(); player = null; f.delete(); next() }
    }
    private fun next() = pump()

    private fun finished() {
        if (queue.isNotEmpty() || player != null || synthBusy) return
        _speaking.value = false
        main.postDelayed({
            val next = afterSpeak; afterSpeak = null
            next?.invoke()
            if (listening) startRecognizer()
        }, 250)
    }

    fun locale(): Locale = if (Lang.bg) Locale.forLanguageTag("bg-BG") else Locale.US

    fun voices(): List<Voice> = runCatching {
        val lang = locale().language
        tts?.voices.orEmpty().filter { it.locale.language == lang }.sortedBy { it.name }
    }.getOrDefault(emptyList())

    fun engineHasLanguage(): Boolean = runCatching {
        (tts?.isLanguageAvailable(locale()) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
    }.getOrDefault(false)

    fun applyVoice(ctx: Context) {
        val t = tts ?: return
        val p = Prefs(ctx)
        runCatching {
            t.language = locale()
            voices().firstOrNull { it.name == p.ttsVoice }?.let { t.voice = it }
            t.setPitch(p.ttsPitch / 100f)
            t.setSpeechRate(p.ttsRate / 100f)
            t.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }
    }

    /** Speaks [text]; the recognizer pauses meanwhile so we never transcribe ourselves. */
    fun speak(ctx: Context, text: String, then: (() -> Unit)? = null) {
        if (text.isBlank()) return
        init(ctx)
        if (_ready.value) applyVoice(ctx)
        stopRecognizer()
        afterSpeak = then
        _transcript.value = _transcript.value + Line(false, text)
        _speaking.value = true
        queue.addLast(text)
        if (_ready.value) pump()
    }

    fun stopSpeaking() {
        queue.clear(); runCatching { tts?.stop() }; synthBusy = false
        player?.let { runCatching { it.stop() }; it.release() }; player = null
        cacheDir()?.listFiles()?.forEach { it.delete() }
        _speaking.value = false; afterSpeak = null
    }

    fun defaultGreeting() = tr(
        "Hello. This number uses a call screening assistant. Please say your name and why you are calling.",
        "Здравейте. Този номер използва асистент за обаждания. Моля, кажете името си и по какъв въпрос се обаждате."
    )

    // ------------------------------------------------------------------ on-device listening
    fun recognitionAvailable(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)

    fun startListening() {
        listening = true
        if (!_speaking.value) main.post { startRecognizer() }
    }

    fun stopListening() {
        listening = false
        main.post { stopRecognizer() }
    }

    private fun startRecognizer() {
        val ctx = appCtx ?: return
        if (!listening || !recognitionAvailable(ctx) || Build.VERSION.SDK_INT < 31) return
        if (recognizer == null) {
            recognizer = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull()
            recognizer?.setRecognitionListener(listener)
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        runCatching { recognizer?.startListening(i) }
        _hearing.value = true
    }

    private fun stopRecognizer() {
        runCatching { recognizer?.cancel() }
        _hearing.value = false
        _partial.value = ""
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(r: Bundle?) {
            _partial.value = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        }
        override fun onResults(r: Bundle?) {
            val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            _partial.value = ""
            if (text.isNotEmpty()) _transcript.value = _transcript.value + Line(true, text)
            restart(150)
        }
        override fun onError(e: Int) {
            _partial.value = ""
            // Language pack missing or service gone: stop quietly instead of spinning.
            if (e == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || e == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { _hearing.value = false; return }
            restart(400)
        }
    }

    private fun restart(ms: Long) = main.postDelayed({ if (listening && !_speaking.value) startRecognizer() }, ms)

    /** Clears per-call state and returns what the caller said (for the encrypted log). */
    fun endCall(): String {
        stopListening(); stopSpeaking()
        val callerText = _transcript.value.filter { it.fromCaller }.joinToString(" / ") { it.text }
        _transcript.value = emptyList()
        main.post { runCatching { recognizer?.destroy() }; recognizer = null }
        return callerText
    }

    fun defaultPhrases(): List<String> = if (Lang.bg) listOf(
        "Да.", "Не.", "Кой се обажда?", "По какъв въпрос?", "Момент, моля.",
        "Не се интересувам, благодаря.", "Моля, не ми звънете повече.", "Обадете се по-късно.", "Изпратете SMS, моля."
    ) else listOf(
        "Yes.", "No.", "Who is calling?", "What is this about?", "One moment, please.",
        "I'm not interested, thank you.", "Please don't call me again.", "Call back later.", "Please send a text message."
    )

    fun quickPhrases(ctx: Context): List<String> =
        Prefs(ctx).phrases.lines().map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { defaultPhrases() }

    fun addPhrase(ctx: Context, phrase: String) {
        val p = Prefs(ctx)
        val cur = quickPhrases(ctx)
        if (phrase.isBlank() || cur.any { it.equals(phrase.trim(), true) }) return
        p.phrases = (cur + phrase.trim()).joinToString("\n")
    }

    // ------------------------------------------------------------------ word filter
    /** Built-in vulgar word stems (BG + EN). Matched at the start of a word, so "лайн" also catches "лайна", "лайно". */
    val defaultBlocked = listOf(
        "пишк", "лайн", "путк", "гъз", "курв", "еба", "ебе", "ебл", "ебан", "хуй", "шиба", "мръсниц", "кучк",
        "fuck", "shit", "dick", "pussy", "bitch", "cunt", "bastard", "whore"
    )

    fun blockedList(ctx: Context): List<String> =
        Prefs(ctx).blockedWords.split('\n', ',').map { it.trim().lowercase() }.filter { it.length >= 2 }.ifEmpty { defaultBlocked }

    /** Returns the first offending word in [text], or null if it may be spoken. */
    fun blockedWord(ctx: Context, text: String): String? {
        if (!Prefs(ctx).wordFilter) return null
        val stems = blockedList(ctx)
        return Regex("[\\p{L}]+").findAll(text.lowercase()).map { it.value }
            .firstOrNull { w -> stems.any { w.startsWith(it) } }
    }
}
