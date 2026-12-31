package com.gpsn0w.voiddial.assist

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.gpsn0w.voiddial.call.CallManager
import com.gpsn0w.voiddial.core.Lang
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Text record of a call ("транскрипция"): Android 10+ doesn't let apps record call audio, but the
 * phone's own speech recogniser can still turn what it hears into text. Every line gets the time and,
 * if chosen, a translation; when the call ends the whole text is sealed in the vault.
 *
 * On stock Android the recogniser hears the other side only through the loudspeaker, so it's turned on.
 */
object Transcriber {
    data class Line(val time: Long, val text: String, val translated: String? = null) {
        fun json() = JSONObject().put("t", time).put("x", text).put("tr", translated ?: "")
        companion object { fun from(o: JSONObject) = Line(o.optLong("t"), o.optString("x"), o.optString("tr").ifBlank { null }) }
    }

    private const val TAG = "VDTranscript"
    private val main = Handler(Looper.getMainLooper())

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active
    private val _lines = MutableStateFlow<List<Line>>(emptyList())
    val lines: StateFlow<List<Line>> = _lines
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status
    private val _needsCloud = MutableStateFlow(false)
    /** No offline model for the language: offer the phone's speech service over the internet. */
    val needsCloud: StateFlow<Boolean> = _needsCloud

    /** The user allowed the speech service over the internet (same setting as for translation). */
    fun allowCloud(ctx: Context) {
        Prefs(ctx).translateCloudAsr = true
        _needsCloud.value = false; _status.value = ""
        onDevice = false
        main.post { runCatching { recognizer?.destroy() }; recognizer = null; listen() }
    }

    private var app: Context? = null
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = true
    private var session = 0
    private var number = ""
    private var started = 0L
    private var speakerForced = false

    /** The language spoken in the call (default: yours). */
    fun spoken(ctx: Context): String = Prefs(ctx).transcribeLang.ifBlank { if (Lang.bg) "bg-BG" else "en-US" }
    /** Translate every line into this language ("" = no translation). */
    fun target(ctx: Context): String = Prefs(ctx).transcribeTo.takeIf { Locale.forLanguageTag(it).language != Locale.forLanguageTag(spoken(ctx)).language }.orEmpty()

    /** Starts the text record of the current call. Returns an error to show, or null. */
    fun start(ctx: Context, callNumber: String): String? {
        if (_active.value) return null
        if (CallManager.calls.value.isEmpty()) return tr("No call in progress.", "Няма разговор.")
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return tr("No speech recognition on this phone.", "Няма разпознаване на говор на този телефон.")
        if (LiveTranslate.active.value) LiveTranslate.stop()
        app = ctx.applicationContext
        number = callNumber; started = System.currentTimeMillis()
        _lines.value = emptyList(); _partial.value = ""; _status.value = ""; _needsCloud.value = false
        onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        // Make sure the translation model is on the phone (ML Kit fetches it once).
        target(ctx).takeIf { it.isNotEmpty() }?.let { t ->
            MlTranslator.refresh { if (!MlTranslator.ready(spoken(ctx), t)) MlTranslator.download(listOf(spoken(ctx), t), wifiOnly = false) }
        }
        if (CallManager.audio.value?.route != android.telecom.CallAudioState.ROUTE_SPEAKER) {
            runCatching { CallManager.setSpeaker(true) }; speakerForced = true
        }
        _active.value = true
        // Debug builds only: "adb shell setprop debug.vd.txdemo 1" adds sample lines (tests saving without speech).
        if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && runCatching {
                Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.vd.txdemo") == "1" }.getOrDefault(false)) {
            add("Здравей, обаждам се за поръчката."); add("Ще дойде утре до обяд.")
        }
        listen()
        return null
    }

    /** Stops and seals what was written. Returns true if something was saved. */
    fun stop(): Boolean {
        if (!_active.value) return false
        _active.value = false
        session++
        val ctx = app
        val text = _lines.value
        main.post {
            runCatching { recognizer?.cancel(); recognizer?.destroy() }; recognizer = null
            if (speakerForced) { runCatching { CallManager.setSpeaker(false) }; speakerForced = false }
            _partial.value = ""; _status.value = ""
        }
        if (ctx == null || text.isEmpty()) return false
        Vault(ctx).saveTranscript(number, started, (System.currentTimeMillis() - started) / 1000,
            spoken(ctx), target(ctx), JSONArray().apply { text.forEach { put(it.json()) } })
        return true
    }

    private fun listen(): Boolean = main.post {
        val ctx = app ?: return@post
        if (!_active.value) return@post
        val my = ++session
        runCatching { recognizer?.cancel() }
        if (recognizer == null) recognizer = runCatching {
            if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        }.getOrNull()
        val r = recognizer ?: run { _status.value = tr("! No speech recognition on this phone.", "! Няма разпознаване на говор на този телефон."); return@post }
        r.setRecognitionListener(listener(my))
        runCatching {
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, spoken(ctx))
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, onDevice)
                // Long pauses are normal in a call: don't end the listening too early.
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L))
        }.onFailure { Log.w(TAG, "start", it) }
        if (!_status.value.startsWith("!")) _status.value = tr("Writing down the call…", "Записвам разговора като текст…")
    }

    private fun listener(my: Int) = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(r: Bundle?) {
            if (my == session) _partial.value = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        }
        override fun onResults(r: Bundle?) {
            if (my != session) return
            val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            _partial.value = ""
            if (text.isNotEmpty()) add(text)
            restart(100)
        }
        override fun onError(e: Int) {
            if (my != session) return
            _partial.value = ""
            when (e) {
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> missingLanguage()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> _status.value = tr("! Allow the microphone for VoidDial.", "! Разреши микрофона за VoidDial.")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                    main.post { runCatching { recognizer?.destroy() }; recognizer = null }; restart(600)
                }
                else -> restart(200) // silence / nothing understood: just keep listening
            }
        }
    }

    private fun missingLanguage() {
        val ctx = app ?: return
        val lang = spoken(ctx)
        if (onDevice) {
            // Ask the phone to fetch its offline model; meanwhile the standard service if the user allows it.
            if (Build.VERSION.SDK_INT >= 33) runCatching {
                recognizer?.triggerModelDownload(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang))
            }
            if (Prefs(ctx).translateCloudAsr) {
                onDevice = false
                main.post { runCatching { recognizer?.destroy() }; recognizer = null; listen() }
                return
            }
        }
        _needsCloud.value = !Prefs(ctx).translateCloudAsr
        _status.value = tr("! The phone has no offline speech model for ${LiveTranslate.name(lang)} yet. It is downloading it; or allow the speech service over the internet in Settings.",
            "! Телефонът още няма офлайн модел за говор на ${LiveTranslate.name(lang)}. Изтегля го; или разреши разпознаването през интернет в Настройки.")
    }

    private fun restart(ms: Long): Boolean = main.postDelayed({ if (_active.value) listen() }, ms)

    private fun add(text: String) {
        val ctx = app ?: return
        val line = Line(System.currentTimeMillis(), text)
        _lines.value = _lines.value + line
        val to = target(ctx)
        if (to.isEmpty()) return
        CallTranslator.translate(ctx, Locale.forLanguageTag(spoken(ctx)).language, Locale.forLanguageTag(to).language, text) { out ->
            main.post {
                val list = _lines.value.toMutableList()
                val at = list.indexOfFirst { it.time == line.time && it.text == text }
                if (at >= 0) { list[at] = list[at].copy(translated = out ?: tr("(not translated)", "(не се преведе)")); _lines.value = list }
            }
        }
    }

    /** Plain text for a .txt file. */
    fun asText(name: String, time: Long, durationSec: Long, spoken: String, target: String, lines: List<Line>): String = buildString {
        val f = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
        val h = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        appendLine(tr("Call", "Разговор") + ": " + name)
        appendLine(f.format(java.util.Date(time)) + " · " + (durationSec / 60) + ":" + "%02d".format(durationSec % 60))
        append(tr("Language", "Език") + ": " + LiveTranslate.name(spoken))
        if (target.isNotEmpty()) append(" → " + LiveTranslate.name(target))
        appendLine(); appendLine()
        lines.forEach { l ->
            appendLine("[" + h.format(java.util.Date(l.time)) + "] " + l.text)
            l.translated?.let { appendLine("           " + it) }
        }
        appendLine()
        appendLine(tr("Written by VoidDial from speech recognition: may contain mistakes.",
            "Записано от VoidDial чрез разпознаване на говор: може да има грешки."))
    }
}
