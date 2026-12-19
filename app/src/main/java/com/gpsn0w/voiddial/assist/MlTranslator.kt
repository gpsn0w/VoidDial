package com.gpsn0w.voiddial.assist

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Collections

/**
 * Google's offline translator (ML Kit), built into VoidDial. Each language is downloaded once
 * (~30 MB) and that is the only thing VoidDial uses the internet for: the text is translated on
 * the phone and never sent anywhere.
 */
object MlTranslator {
    private const val TAG = "VDMlKit"
    private val downloaded: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val clients = HashMap<String, Translator>()

    @Volatile var downloading = false; private set
    @Volatile var waitingForWifi = false; private set
    /** Why the last download failed, if it did. */
    @Volatile var lastError: String? = null; private set

    private fun code(lang: String): String? = TranslateLanguage.fromLanguageTag(lang)

    /** Refreshes which languages are on the phone (asynchronous; the cache is what [state] reads). */
    fun refresh(then: () -> Unit = {}) {
        runCatching {
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java)
                .addOnSuccessListener { set ->
                    synchronized(downloaded) { downloaded.clear(); downloaded += set.map { it.language } }
                    then()
                }
                .addOnFailureListener { Log.w(TAG, "refresh failed", it); then() }
        }.onFailure { Log.w(TAG, "refresh crashed", it); then() }
    }

    fun ready(from: String, to: String): Boolean {
        val a = code(from) ?: return false; val b = code(to) ?: return false
        return a in downloaded && b in downloaded
    }

    fun state(from: String, to: String): CallTranslator.State = when {
        code(from) == null || code(to) == null -> CallTranslator.State.MISSING
        ready(from, to) -> CallTranslator.State.READY
        downloading -> CallTranslator.State.DOWNLOADING
        else -> CallTranslator.State.DOWNLOAD
    }

    /** Downloads the missing languages of [langs]; with [wifiOnly] Google waits for Wi-Fi. */
    fun download(langs: List<String>, wifiOnly: Boolean, done: (Boolean) -> Unit = {}) {
        val need = langs.mapNotNull { code(it) }.distinct().filter { it !in downloaded }
        if (need.isEmpty()) return done(true)
        downloading = true; waitingForWifi = wifiOnly; lastError = null
        val cond = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        runCatching {
            val m = RemoteModelManager.getInstance()
            Tasks.whenAll(need.map { m.download(TranslateRemoteModel.Builder(it).build(), cond) })
                .addOnCompleteListener { t ->
                    lastError = t.exception?.message
                    if (!t.isSuccessful) Log.w(TAG, "download failed", t.exception)
                    refresh { downloading = false; waitingForWifi = false; done(t.isSuccessful) }
                }
        }.onFailure { downloading = false; waitingForWifi = false; lastError = it.message; done(false) }
    }

    /** Translates on the phone; [done] gets null when it cannot. Calls back on the main thread. */
    fun translate(from: String, to: String, text: String, done: (String?) -> Unit) {
        val a = code(from); val b = code(to)
        if (a == null || b == null) return done(null)
        val c = synchronized(clients) {
            clients.getOrPut("$a>$b") { Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(a).setTargetLanguage(b).build()) }
        }
        runCatching {
            c.translate(text).addOnSuccessListener { done(it?.takeIf { s -> s.isNotBlank() }) }
                .addOnFailureListener { Log.w(TAG, "translate failed", it); done(null) }
        }.onFailure { done(null) }
    }

    fun release() = synchronized(clients) { clients.values.forEach { runCatching { it.close() } }; clients.clear() }
}
