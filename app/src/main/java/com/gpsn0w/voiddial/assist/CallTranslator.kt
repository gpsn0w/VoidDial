package com.gpsn0w.voiddial.assist

import android.content.Context
import android.icu.util.ULocale
import android.os.Build
import android.view.translation.TranslationCapability
import android.view.translation.TranslationContext
import android.view.translation.TranslationManager
import android.view.translation.TranslationRequest
import android.view.translation.TranslationRequestValue
import android.view.translation.TranslationSpec
import android.view.translation.Translator
import java.util.concurrent.Executors

/**
 * On-device text translation through Android's own TranslationManager (Android 12+; on Pixel it is
 * Android System Intelligence), next to VoidDial's built-in ML Kit translator. Text never leaves the phone.
 */
object CallTranslator {
    private val exec = Executors.newSingleThreadExecutor()
    private val translators = HashMap<String, Translator>()

    enum class State { READY, DOWNLOAD, DOWNLOADING, MISSING }

    private fun tm(ctx: Context) = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(TranslationManager::class.java) else null

    /** Whether [from] → [to] (e.g. "en" → "bg") can be translated on this phone, by either engine. */
    fun state(ctx: Context, from: String, to: String): State {
        val ml = MlTranslator.state(from, to)
        if (ml == State.READY) return ml
        val g = googleState(ctx, from, to)
        return if (g == State.READY || ml == State.MISSING) g else ml
    }

    /** The phone's own on-device translation (Android System Intelligence on Pixel). */
    fun googleState(ctx: Context, from: String, to: String): State {
        if (Build.VERSION.SDK_INT < 31) return State.MISSING
        val caps = runCatching {
            tm(ctx)?.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
        }.getOrNull().orEmpty()
        val c = caps.firstOrNull { it.sourceSpec.locale.language == from && it.targetSpec.locale.language == to }
            ?: return State.MISSING
        return when (c.state) {
            TranslationCapability.STATE_ON_DEVICE -> State.READY
            TranslationCapability.STATE_AVAILABLE_TO_DOWNLOAD -> State.DOWNLOAD
            TranslationCapability.STATE_DOWNLOADING -> State.DOWNLOADING
            else -> State.MISSING
        }
    }

    /** All on-device pairs, for diagnostics. */
    fun describe(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 31) return "API<31"
        return runCatching {
            tm(ctx)?.getOnDeviceTranslationCapabilities(TranslationSpec.DATA_FORMAT_TEXT, TranslationSpec.DATA_FORMAT_TEXT)
                ?.filter { it.sourceSpec.locale.language in setOf("en", "bg") && it.targetSpec.locale.language in setOf("en", "bg") }
                ?.joinToString { "${it.sourceSpec.locale}->${it.targetSpec.locale}:${it.state}" } ?: "no service"
        }.getOrElse { "error: $it" }
    }

    /** Translates [text] with VoidDial's built-in translator, else the phone's own pack; [done] gets null when neither can. */
    fun translate(ctx: Context, from: String, to: String, text: String, done: (String?) -> Unit) {
        if (text.isBlank()) return done(null)
        val google = Build.VERSION.SDK_INT >= 31 && googleState(ctx, from, to) == State.READY
        if (MlTranslator.ready(from, to)) return MlTranslator.translate(from, to, text, done)
        if (!google) return done(null)
        val key = "$from>$to"
        val ready = synchronized(translators) { translators[key]?.takeIf { !it.isDestroyed } }
        if (ready != null) return run(ready, text, done)
        val m = tm(ctx) ?: return done(null)
        val tc = TranslationContext.Builder(
            TranslationSpec(ULocale(from), TranslationSpec.DATA_FORMAT_TEXT),
            TranslationSpec(ULocale(to), TranslationSpec.DATA_FORMAT_TEXT)
        ).build()
        runCatching {
            m.createOnDeviceTranslator(tc, exec) { t ->
                if (t == null) done(null) else { synchronized(translators) { translators[key] = t }; run(t, text, done) }
            }
        }.onFailure { done(null) }
    }

    private fun run(t: Translator, text: String, done: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 31) return done(null)
        val req = TranslationRequest.Builder()
            .setTranslationRequestValues(listOf(TranslationRequestValue.forText(text))).build()
        runCatching {
            t.translate(req, null, exec) { r ->
                val v = r.translationResponseValues
                done(if (v.size() > 0) v.valueAt(0).text?.toString()?.takeIf { it.isNotBlank() } else null)
            }
        }.onFailure { done(null) }
    }

    fun release(ctx: Context? = null) {
        synchronized(translators) { translators.values.forEach { runCatching { it.destroy() } }; translators.clear() }
        MlTranslator.release()
    }
}
