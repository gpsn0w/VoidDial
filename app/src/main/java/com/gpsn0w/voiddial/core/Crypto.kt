package com.gpsn0w.voiddial.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * VoidDial crypto primitives.
 *
 *  - Password -> PBKDF2-HMAC-SHA256 -> KEK, which wraps a random 256-bit data key (DEK).
 *  - DEK wraps an RSA-3072 private key. The public key is stored in clear, so the app can
 *    SEAL data (recordings, private call log, intrusions) while locked, but only OPEN it
 *    after the right password. Nothing readable is ever written while the vault is locked.
 *  - The whole vault header is additionally wrapped by a non-exportable Android Keystore key
 *    (StrongBox/TEE when available), so copied files cannot be brute-forced off the device.
 *    Deleting that key = crypto-shredding of everything.
 */
object Crypto {
    private val rnd = SecureRandom()
    private const val KS = "AndroidKeyStore"
    private const val WRAP_ALIAS = "vd_wrap"
    private const val TAG_ALIAS = "vd_tag"
    /** Kept moderate on purpose: the vault header is also bound to the hardware Keystore, so offline
     *  brute force needs the physical device, and online guessing is capped by the wipe limit. */
    const val PBKDF2_ITER = 60_000

    fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }

    // ---------- AES-GCM with raw keys: output = nonce(12) || ciphertext+tag ----------
    fun gcmEncrypt(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val nonce = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        aad?.let { c.updateAAD(it) }
        return nonce + c.doFinal(plain)
    }

    fun gcmDecrypt(key: ByteArray, blob: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, blob, 0, 12))
        aad?.let { c.updateAAD(it) }
        return c.doFinal(blob, 12, blob.size - 12)
    }

    fun pbkdf2(pass: CharArray, salt: ByteArray, iter: Int = PBKDF2_ITER): ByteArray {
        val spec = PBEKeySpec(pass, salt, iter, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    // ---------- Android Keystore (device-bound) ----------
    private fun ks() = KeyStore.getInstance(KS).apply { load(null) }

    private fun genKey(alias: String, algo: String, purposes: Int, strongBox: Boolean) {
        val g = KeyGenerator.getInstance(algo, KS)
        val b = KeyGenParameterSpec.Builder(alias, purposes)
        if (algo == KeyProperties.KEY_ALGORITHM_AES) {
            b.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
        }
        if (strongBox) b.setIsStrongBoxBacked(true)
        g.init(b.build())
        g.generateKey()
    }

    private fun keystoreKey(alias: String, algo: String, purposes: Int): SecretKey {
        val ks = ks()
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        try {
            genKey(alias, algo, purposes, strongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            genKey(alias, algo, purposes, strongBox = false)
        } catch (_: Exception) {
            genKey(alias, algo, purposes, strongBox = false)
        }
        return ks().getKey(alias, null) as SecretKey
    }

    private fun wrapKey() = keystoreKey(
        WRAP_ALIAS, KeyProperties.KEY_ALGORITHM_AES,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )

    private fun tagKey() = keystoreKey(TAG_ALIAS, KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KeyProperties.PURPOSE_SIGN)

    fun deviceWrap(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrapKey())
        return c.iv + c.doFinal(plain)
    }

    fun deviceUnwrap(blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, blob, 0, 12))
        return c.doFinal(blob, 12, blob.size - 12)
    }

    /** Destroys the device-bound keys: every vault file becomes permanently unreadable. */
    fun shredDeviceKeys() {
        runCatching { ks().deleteEntry(WRAP_ALIAS) }
        runCatching { ks().deleteEntry(TAG_ALIAS) }
        Biometric.deleteKey()
    }

    /** Keyed, non-reversible tag of a phone number. Lets the locked app recognise vault numbers. */
    fun hmac(key: ByteArray, msg: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(msg)

    fun numberTag(number: String): String {
        val n = normalize(number)
        if (n.isEmpty()) return ""
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(tagKey())
        return mac.doFinal(n.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
    }

    /** Digits only, last 9 — so "+359 88 123 4567" and "0881234567" match. */
    fun normalize(number: String): String = number.filter { it.isDigit() }.takeLast(9)

    // ---------- RSA sealed box ----------
    private val oaep = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
    private fun rsa() = Cipher.getInstance("RSA/ECB/OAEPPadding")

    fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
    fun publicFrom(b: ByteArray): PublicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(b))
    fun privateFrom(b: ByteArray): PrivateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(b))

    private fun wrapFor(pub: PublicKey, k: ByteArray): ByteArray =
        rsa().apply { init(Cipher.ENCRYPT_MODE, pub, oaep) }.doFinal(k)

    private fun unwrapWith(priv: PrivateKey, w: ByteArray): ByteArray =
        rsa().apply { init(Cipher.DECRYPT_MODE, priv, oaep) }.doFinal(w)

    fun seal(pub: PublicKey, plain: ByteArray): ByteArray {
        val k = random(32)
        val w = wrapFor(pub, k)
        val body = gcmEncrypt(k, plain)
        k.fill(0)
        return ByteBuffer.allocate(2 + w.size + body.size).putShort(w.size.toShort()).put(w).put(body).array()
    }

    fun open(priv: PrivateKey, sealed: ByteArray): ByteArray {
        val bb = ByteBuffer.wrap(sealed)
        val w = ByteArray(bb.short.toInt() and 0xFFFF).also { bb.get(it) }
        val body = ByteArray(bb.remaining()).also { bb.get(it) }
        val k = unwrapWith(priv, w)
        try { return gcmDecrypt(k, body) } finally { k.fill(0) }
    }

    // ---------- Chunked streaming seal for big files (recordings) ----------
    private val MAGIC = byteArrayOf('V'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
    private const val CHUNK = 64 * 1024

    private fun chunkAad(i: Long, last: Boolean) =
        ByteBuffer.allocate(9).putLong(i).put(if (last) 1 else 0).array()

    fun sealFile(pub: PublicKey, src: File, dst: File) {
        val k = random(32)
        try {
            DataOutputStream(dst.outputStream().buffered()).use { out ->
                out.write(MAGIC)
                val w = wrapFor(pub, k)
                out.writeShort(w.size); out.write(w)
                src.inputStream().buffered().use { inp ->
                    val buf = ByteArray(CHUNK)
                    var idx = 0L
                    var n = readFully(inp, buf)
                    while (true) {
                        val next = ByteArray(CHUNK)
                        val m = if (n == CHUNK) readFully(inp, next) else 0
                        val last = m <= 0
                        val ct = gcmEncrypt(k, buf.copyOf(maxOf(n, 0)), chunkAad(idx, last))
                        out.writeInt(ct.size); out.write(ct)
                        if (last) break
                        System.arraycopy(next, 0, buf, 0, m); n = m; idx++
                    }
                    buf.fill(0)
                }
            }
        } finally { k.fill(0) }
    }

    fun openFile(priv: PrivateKey, src: File, dst: File) {
        DataInputStream(src.inputStream().buffered()).use { inp ->
            val m = ByteArray(4); inp.readFully(m)
            require(m.contentEquals(MAGIC)) { "bad magic" }
            val w = ByteArray(inp.readUnsignedShort()); inp.readFully(w)
            val k = unwrapWith(priv, w)
            try {
                dst.outputStream().buffered().use { out ->
                    var idx = 0L
                    var sawLast = false
                    while (true) {
                        val len = try { inp.readInt() } catch (_: EOFException) { break }
                        val ct = ByteArray(len); inp.readFully(ct)
                        val pt = try { gcmDecrypt(k, ct, chunkAad(idx, false)) } catch (_: Exception) {
                            sawLast = true; gcmDecrypt(k, ct, chunkAad(idx, true))
                        }
                        out.write(pt); idx++
                        if (sawLast) break
                    }
                    require(sawLast) { "truncated" }
                }
            } finally { k.fill(0) }
        }
    }

    private fun readFully(inp: java.io.InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val r = inp.read(buf, off, buf.size - off)
            if (r < 0) break
            off += r
        }
        return off
    }

    /** Best-effort overwrite before delete (flash wear-levelling means this is not a guarantee). */
    fun shred(f: File) {
        if (!f.exists()) return
        if (f.isDirectory) { f.listFiles()?.forEach { shred(it) }; f.delete(); return }
        runCatching {
            val zeros = ByteArray(8192)
            f.outputStream().use { o -> var left = f.length(); while (left > 0) { val n = minOf(left, 8192L).toInt(); o.write(zeros, 0, n); left -= n } }
        }
        f.delete()
    }
}
