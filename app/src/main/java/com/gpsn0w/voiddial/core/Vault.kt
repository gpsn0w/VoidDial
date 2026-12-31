package com.gpsn0w.voiddial.core

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.security.MessageDigest
import java.security.PublicKey
import java.util.UUID

/**
 * Encrypted on-device vault.
 *
 * Unlock never says "wrong password": a wrong password silently opens the DECOY (an empty,
 * fully working dialer). Optional wipe password and failed-attempt limit crypto-shred the vault.
 */
class Vault(private val ctx: Context) {
    /** Opened log entries, only while unlocked with [key]. */
    private object LogCache { var key: java.security.PrivateKey? = null; var items: MutableList<PrivateLogEntry>? = null }

    companion object {
        /** Forgets everything opened in memory (called on lock). */
        fun dropCache() = synchronized(LogCache) { LogCache.key = null; LogCache.items = null }
    }

    private val prefs = Prefs(ctx)
    private val dir get() = File(ctx.filesDir, "v").apply { mkdirs() }
    private val metaFile get() = File(dir, "meta")
    private val contactsFile get() = File(dir, "contacts")
    private val blockFile get() = File(dir, "blocked")
    private val logFile get() = File(dir, "log")
    private val speedFile get() = File(dir, "speed")
    val recDir get() = File(dir, "rec").apply { mkdirs() }

    fun exists() = metaFile.exists() || prefs.wiped

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun readMeta(): JSONObject = JSONObject(String(Crypto.deviceUnwrap(metaFile.readBytes())))
    private fun writeMeta(o: JSONObject) {
        val tmp = File(dir, "meta.tmp")
        tmp.writeBytes(Crypto.deviceWrap(o.toString().toByteArray()))
        tmp.renameTo(metaFile)
    }

    fun publicKey(): PublicKey? = runCatching { Crypto.publicFrom(unb64(readMeta().getString("pub"))) }.getOrNull()

    // ------------------------------------------------------------------ setup / unlock
    fun setup(password: CharArray) {
        val salt = Crypto.random(16)
        val kek = Crypto.pbkdf2(password, salt)
        val dek = Crypto.random(32)
        val kp = Crypto.newKeyPair()
        val meta = JSONObject()
            .put("v", 1)
            .put("salt", b64(salt))
            .put("iter", Crypto.PBKDF2_ITER)
            .put("wdek", b64(Crypto.gcmEncrypt(kek, dek, "dek".toByteArray())))
            .put("pub", b64(kp.public.encoded))
            .put("wpriv", b64(Crypto.gcmEncrypt(dek, kp.private.encoded, "priv".toByteArray())))
        writeMeta(meta)
        kek.fill(0); dek.fill(0)
        prefs.failed = 0
        prefs.wiped = false
        Session.enterReal(kp.private)
    }

    /**
     * One key derivation serves both checks (real passcode and panic passcode share the salt),
     * so every attempt costs the same and nothing leaks through timing.
     */
    fun unlock(password: CharArray): Mode {
        // Never wipes, so guessing is slowed instead: after 5 wrong passcodes in a row every try (the real
        // one too, so timing says nothing) waits 1, 2, 4… up to 30 s. Fingerprint is never slowed.
        throttleMs(prefs.failed).takeIf { it > 0 }?.let { Thread.sleep(it) }
        if (prefs.wiped || !metaFile.exists()) {
            Crypto.pbkdf2(password, Crypto.random(16)) // equal cost
            Session.enterDecoy(); return Mode.DECOY
        }
        val meta = runCatching { readMeta() }.getOrElse {
            Session.enterDecoy(); return Mode.DECOY
        }
        val k = Crypto.pbkdf2(password, unb64(meta.getString("salt")), meta.optInt("iter", Crypto.PBKDF2_ITER))
        val dek = runCatching { Crypto.gcmDecrypt(k, unb64(meta.getString("wdek")), "dek".toByteArray()) }.getOrNull()
        val fakeTag = Crypto.hmac(k, "panic".toByteArray())
        k.fill(0)
        if (dek != null) {
            val priv = Crypto.privateFrom(Crypto.gcmDecrypt(dek, unb64(meta.getString("wpriv")), "priv".toByteArray()))
            dek.fill(0)
            prefs.failed = 0
            Session.enterReal(priv)
            return Mode.REAL
        }

        // Nothing is ever wiped: the fake passcode and every other wrong passcode open the decoy.
        // The fake one isn't counted as an intrusion attempt, but it is noted for the owner.
        val stored = meta.optString("whash")
        if (stored.isNotEmpty() && MessageDigest.isEqual(unb64(stored), fakeTag)) {
            val t = System.currentTimeMillis()
            appendLog(PrivateLogEntry(LogKind.INTRUSION, "", t, note = "fake"))
            Intruder.snap(ctx, t)
        } else {
            val f = prefs.failed + 1
            prefs.failed = f
            val t = System.currentTimeMillis()
            appendLog(PrivateLogEntry(LogKind.INTRUSION, "", t, note = "attempt $f"))
            Intruder.snap(ctx, t)
        }
        Session.enterDecoy()
        return Mode.DECOY
    }

    /** Wait before checking a passcode after [failed] wrong ones in a row. */
    fun throttleMs(failed: Int): Long = if (failed < 5) 0L else minOf(30_000L, 1000L shl minOf(failed - 5, 5))

    // ------------------------------------------------------------------ lock off (user's choice)
    /** Lock protection is off: the vault key is kept under the phone's hardware key (no PIN, no finger). */
    fun hasNoLock(): Boolean = runCatching { readMeta().has("wopen") }.getOrDefault(false)

    fun enableNoLock(): Boolean = runCatching {
        val priv = Session.privateKey ?: return false
        writeMeta(readMeta().put("wopen", b64(Crypto.deviceWrap(priv.encoded))))
        true
    }.getOrDefault(false)

    fun disableNoLock() { runCatching { val m = readMeta(); m.remove("wopen"); writeMeta(m) } }

    fun unlockNoLock(): Boolean = runCatching {
        val bytes = Crypto.deviceUnwrap(unb64(readMeta().getString("wopen")))
        val priv = Crypto.privateFrom(bytes)
        bytes.fill(0)
        Session.enterReal(priv)
        true
    }.getOrDefault(false)

    // ------------------------------------------------------------------ fingerprint
    fun hasBiometric(): Boolean = runCatching { readMeta().has("wbio") }.getOrDefault(false)

    /** IV needed to start the fingerprint prompt, or null if fingerprint unlock is off. */
    fun biometricWeak(): Boolean = runCatching { readMeta().optBoolean("bio_weak") }.getOrDefault(false)

    /** The key was made so the system prompt can also take the phone's PIN (v0.9.4+). */
    fun biometricDevice(): Boolean = runCatching { readMeta().optBoolean("bio_dev") }.getOrDefault(false)

    fun biometricIv(): ByteArray? = runCatching { unb64(readMeta().getString("bio_iv")) }.getOrNull()

    /** Called after a successful fingerprint prompt with an ENCRYPT cipher, while unlocked. */
    fun enableBiometric(cipher: javax.crypto.Cipher, weakMode: Boolean = false): Boolean = runCatching {
        val priv = Session.privateKey ?: return false
        val ct = cipher.doFinal(priv.encoded)
        writeMeta(readMeta().put("wbio", b64(ct)).put("bio_iv", b64(cipher.iv)).put("bio_weak", weakMode).put("bio_dev", false))
        true
    }.getOrDefault(false)

    fun disableBiometric() {
        runCatching { val m = readMeta(); m.remove("wbio"); m.remove("bio_iv"); m.remove("bio_weak"); m.remove("bio_dev"); writeMeta(m) }
        Biometric.deleteKey()
    }

    /** Called after a successful fingerprint prompt with a DECRYPT cipher. Never enters the decoy. */
    fun unlockBiometric(cipher: javax.crypto.Cipher): Boolean = runCatching {
        val bytes = cipher.doFinal(unb64(readMeta().getString("wbio")))
        val priv = Crypto.privateFrom(bytes)
        bytes.fill(0)
        prefs.failed = 0
        Session.enterReal(priv)
        true
    }.getOrDefault(false)

    /** Emergency access from the lock screen: opens the decoy dialer, never the vault, never counted as a failure. */
    fun unlockEmergency() = Session.enterEmergency()

    fun verifyPassword(password: CharArray): Boolean = runCatching {
        val meta = readMeta()
        val kek = Crypto.pbkdf2(password, unb64(meta.getString("salt")), meta.optInt("iter", Crypto.PBKDF2_ITER))
        Crypto.gcmDecrypt(kek, unb64(meta.getString("wdek")), "dek".toByteArray()).fill(0); kek.fill(0); true
    }.getOrDefault(false)

    fun changePassword(old: CharArray, new: CharArray): Boolean = runCatching {
        val meta = readMeta()
        val oldKek = Crypto.pbkdf2(old, unb64(meta.getString("salt")), meta.optInt("iter", Crypto.PBKDF2_ITER))
        val dek = Crypto.gcmDecrypt(oldKek, unb64(meta.getString("wdek")), "dek".toByteArray())
        val salt = Crypto.random(16)
        val kek = Crypto.pbkdf2(new, salt)
        meta.put("salt", b64(salt)).put("iter", Crypto.PBKDF2_ITER)
            .put("wdek", b64(Crypto.gcmEncrypt(kek, dek, "dek".toByteArray())))
        meta.remove("whash") // panic passcode is bound to the old salt; user re-sets it
        writeMeta(meta)
        dek.fill(0); kek.fill(0); oldKek.fill(0); true
    }.getOrDefault(false)

    /** Fake passcode: opens the decoy (any wrong passcode does too, but this one you can hand over). */
    fun setWipePassword(pw: CharArray?) {
        val meta = readMeta()
        if (pw == null || pw.isEmpty()) {
            meta.remove("whash")
        } else {
            val k = Crypto.pbkdf2(pw, unb64(meta.getString("salt")), meta.optInt("iter", Crypto.PBKDF2_ITER))
            meta.put("whash", b64(Crypto.hmac(k, "panic".toByteArray())))
            k.fill(0)
        }
        writeMeta(meta)
    }

    fun hasWipePassword() = runCatching { readMeta().optString("whash").isNotEmpty() }.getOrDefault(false)

    /** Crypto-shred: destroy device keys first (instantly unrecoverable), then overwrite files. */
    fun wipe() {
        Crypto.shredDeviceKeys()
        Crypto.shred(dir)
        Crypto.shred(ctx.cacheDir)
        prefs.clearAll()
        prefs.wiped = true
        Session.lock()
    }

    // ------------------------------------------------------------------ sealed JSON stores
    private fun readArray(f: File): JSONArray {
        val k = Session.privateKey ?: return JSONArray()
        if (!f.exists()) return JSONArray()
        return runCatching { JSONArray(String(Crypto.open(k, f.readBytes()))) }.getOrDefault(JSONArray())
    }

    private fun writeArray(f: File, a: JSONArray) {
        val pub = publicKey() ?: return
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(Crypto.seal(pub, a.toString().toByteArray()))
        tmp.renameTo(f)
    }

    fun contacts(): List<HiddenContact> = readArray(contactsFile).mapObjects { HiddenContact.from(it) }.sortedBy { it.name.lowercase() }

    fun saveContacts(list: List<HiddenContact>) {
        if (!Session.isReal) return
        writeArray(contactsFile, JSONArray(list.map { it.json() }))
        prefs.vaultTags = list.map { Crypto.numberTag(it.number) }.filter { it.isNotEmpty() }.toSet()
    }

    fun addContact(name: String, number: String) =
        saveContacts(contacts() + HiddenContact(UUID.randomUUID().toString(), name.trim(), number.trim()))

    fun deleteContact(id: String) = saveContacts(contacts().filterNot { it.id == id })

    /** Speed dial 2–9, encrypted like the contacts (real vault only): digit → (name, number). */
    fun speedDial(): Map<Int, Pair<String, String>> {
        val a = readArray(speedFile)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .associate { it.optInt("k") to (it.optString("name") to it.optString("number")) }
            .filter { it.key in 2..9 && it.value.second.isNotBlank() }
    }

    fun setSpeedDial(k: Int, name: String?, number: String?) {
        if (!Session.isReal || k !in 2..9) return
        val m = speedDial().toMutableMap()
        if (number.isNullOrBlank()) m.remove(k) else m[k] = (name?.takeIf { it.isNotBlank() } ?: number) to number
        writeArray(speedFile, JSONArray(m.map { (d, e) -> JSONObject().put("k", d).put("name", e.first).put("number", e.second) }))
    }

    fun blocked(): List<BlockedNumber> = readArray(blockFile).mapObjects { BlockedNumber.from(it) }

    fun saveBlocked(list: List<BlockedNumber>) {
        if (!Session.isReal) return
        writeArray(blockFile, JSONArray(list.map { it.json() }))
        prefs.blockTags = list.map { Crypto.numberTag(it.number) }.filter { it.isNotEmpty() }.toSet()
    }

    fun isVaultNumber(number: String?) = !number.isNullOrBlank() && Crypto.numberTag(number) in prefs.vaultTags
    fun isBlockedNumber(number: String?) = !number.isNullOrBlank() && Crypto.numberTag(number) in prefs.blockTags

    fun nameFor(number: String?): String? {
        if (number.isNullOrBlank() || !Session.isReal) return null
        val n = Crypto.normalize(number)
        return contacts().firstOrNull { Crypto.normalize(it.number) == n }?.name
    }

    // ------------------------------------------------------------------ append-only sealed log
    @Synchronized
    fun appendLog(e: PrivateLogEntry) {
        val pub = publicKey() ?: return
        val rec = Crypto.seal(pub, e.json().toString().toByteArray())
        synchronized(LogCache) {
            DataOutputStream(java.io.FileOutputStream(logFile, true).buffered()).use { it.writeInt(rec.size); it.write(rec) }
            if (LogCache.key != null && LogCache.key === Session.privateKey) LogCache.items?.add(e)
        }
    }

    /**
     * Every entry is sealed on its own (so it can be written while locked), which makes reading them all
     * slow once the log is long. While unlocked the opened entries are kept in memory; locking drops them.
     */
    fun log(): List<PrivateLogEntry> {
        val k = Session.privateKey ?: return emptyList()
        synchronized(LogCache) { if (LogCache.key === k) LogCache.items?.let { return it.sortedByDescending { e -> e.time } } }
        val out = ArrayList<PrivateLogEntry>()
        if (logFile.exists()) runCatching {
            var good = 0L; var broken = false; val size = logFile.length()
            DataInputStream(logFile.inputStream().buffered()).use { inp ->
                while (true) {
                    val len = try { inp.readInt() } catch (_: EOFException) { if (good < logFile.length()) broken = true; break }
                    if (len <= 0 || len > 1_000_000) { broken = true; break }
                    val b = ByteArray(len)
                    // A record cut short (app killed mid-write) ends the log instead of crashing on it.
                    try { inp.readFully(b) } catch (_: EOFException) { broken = true; break }
                    good += 4 + len
                    runCatching { out += PrivateLogEntry.from(JSONObject(String(Crypto.open(k, b)))) }
                }
            }
            // Cut the damaged tail off, or every entry written after it would stay unreadable.
            if (broken) synchronized(LogCache) {
                // Only if nothing was appended meanwhile (a call ending on another thread).
                if (logFile.length() == size) runCatching { java.io.RandomAccessFile(logFile, "rw").use { it.setLength(good) } }
            }
        }
        synchronized(LogCache) { if (Session.privateKey === k) { LogCache.key = k; LogCache.items = ArrayList(out) } }
        return out.sortedByDescending { it.time }
    }

    @Synchronized
    fun rewriteLog(keep: (PrivateLogEntry) -> Boolean) {
        if (!Session.isReal) return
        val entries = log().filter(keep).sortedBy { it.time }
        Crypto.shred(logFile)
        dropCache()
        entries.forEach { appendLog(it) }
        val k = Session.privateKey
        if (k != null) synchronized(LogCache) { LogCache.key = k; LogCache.items = ArrayList(entries) }
    }

    // ------------------------------------------------------------------ recordings
    fun storeRecording(plain: File, number: String, start: Long, durationSec: Long) {
        val pub = publicKey() ?: run { Crypto.shred(plain); return }
        val id = UUID.randomUUID().toString()
        val data = File(recDir, "$id.vdr")
        Crypto.sealFile(pub, plain, data)
        val info = RecordingInfo(id, number, start, durationSec, plain.length())
        File(recDir, "$id.meta").writeBytes(Crypto.seal(pub, info.json().toString().toByteArray()))
        Crypto.shred(plain)
    }

    fun recordings(): List<RecordingInfo> {
        val k = Session.privateKey ?: return emptyList()
        return recDir.listFiles { f -> f.name.endsWith(".meta") }.orEmpty().mapNotNull {
            runCatching { RecordingInfo.from(JSONObject(String(Crypto.open(k, it.readBytes())))) }.getOrNull()
        }.sortedByDescending { it.time }
    }

    /** Decrypts into the cache for playback; caller must shred the returned file afterwards. */
    fun decryptRecording(id: String): File? {
        val k = Session.privateKey ?: return null
        val out = File(ctx.cacheDir, "play-$id.m4a")
        return runCatching { Crypto.openFile(k, File(recDir, "$id.vdr"), out); out }.getOrNull()
    }

    private val txDir get() = File(dir, "tx").apply { mkdirs() }

    /** Seals a call's text record with the public key (works while locked). */
    fun saveTranscript(number: String, time: Long, durationSec: Long, spoken: String, target: String, lines: JSONArray) {
        val pub = publicKey() ?: return
        val id = UUID.randomUUID().toString()
        val o = JSONObject().put("id", id).put("n", number).put("t", time).put("d", durationSec).put("s", spoken).put("to", target).put("l", lines)
        File(txDir, "$id.vdt").writeBytes(Crypto.seal(pub, o.toString().toByteArray()))
    }

    fun transcripts(): List<TranscriptInfo> {
        val k = Session.privateKey ?: return emptyList()
        return txDir.listFiles { f -> f.name.endsWith(".vdt") }.orEmpty().mapNotNull { f ->
            runCatching {
                val o = JSONObject(String(Crypto.open(k, f.readBytes())))
                val a = o.getJSONArray("l")
                TranscriptInfo(o.getString("id"), o.optString("n"), o.optLong("t"), o.optLong("d"), o.optString("s"), o.optString("to"),
                    (0 until a.length()).map { com.gpsn0w.voiddial.assist.Transcriber.Line.from(a.getJSONObject(it)) })
            }.getOrNull()
        }.sortedByDescending { it.time }
    }

    fun deleteTranscript(id: String) = Crypto.shred(File(txDir, "$id.vdt"))

    fun deleteRecording(id: String) {
        Crypto.shred(File(recDir, "$id.vdr")); Crypto.shred(File(recDir, "$id.meta"))
    }

    fun clearPlaybackCache(includeRecordingTemp: Boolean = false) {
        ctx.cacheDir.listFiles()?.filter {
            it.name.startsWith("play-") || (includeRecordingTemp && it.name.startsWith("rec-"))
        }?.forEach { Crypto.shred(it) }
    }
}
