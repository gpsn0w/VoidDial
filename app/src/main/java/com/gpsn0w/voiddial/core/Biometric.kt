package com.gpsn0w.voiddial.core

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fingerprint unlock.
 *
 * The vault's private key is additionally encrypted with an Android Keystore AES key that
 *  - only works right after a strong biometric match (per-use auth, no timeout window),
 *  - is invalidated when a new fingerprint is enrolled (an attacker can't add their own finger),
 *  - never leaves the secure hardware (StrongBox/TEE).
 * A failed or cancelled fingerprint never opens the decoy and never counts as a wrong attempt;
 * it just falls back to the passcode field.
 */
object Biometric {
    private const val ALIAS = "vd_bio"
    /** Fallback for phones whose sensor is only Class 2 ("weak"): such sensors can't unlock
     *  Keystore keys, so the key is hardware-bound but released after the system prompt. */
    private const val ALIAS_WEAK = "vd_bio_w"
    private fun ks() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** Class 3 sensor that can unlock Keystore keys. */
    fun strong(ctx: Context): Boolean = runCatching {
        val bm = ctx.getSystemService(BiometricManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        else @Suppress("DEPRECATION") bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    fun weak(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 30 && runCatching {
        ctx.getSystemService(BiometricManager::class.java)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    fun available(ctx: Context): Boolean = strong(ctx) || weak(ctx)

    /** Why it can't be enabled, for a helpful message (null = it can). */
    fun problem(ctx: Context): String? {
        if (available(ctx)) return null
        val code = runCatching {
            val bm = ctx.getSystemService(BiometricManager::class.java)
            if (Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            else @Suppress("DEPRECATION") bm.canAuthenticate()
        }.getOrDefault(-1)
        return when (code) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> com.gpsn0w.voiddial.core.tr("No fingerprint is set up. Add one in the phone's Settings → Security.", "Няма записан отпечатък. Добави от Настройки на телефона → Сигурност.")
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> com.gpsn0w.voiddial.core.tr("The fingerprint sensor is not available right now.", "Сензорът за отпечатък не е достъпен в момента.")
            else -> com.gpsn0w.voiddial.core.tr("Fingerprint can't be used on this phone (code $code).", "Отпечатъкът не може да се ползва на този телефон (код $code).")
        }
    }

    private fun newKey(strongBox: Boolean): SecretKey {
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        // The key can't be used while the phone itself is locked, even with a finger on the sensor.
        if (Build.VERSION.SDK_INT >= 28) b.setUnlockedDeviceRequired(true)
        if (Build.VERSION.SDK_INT >= 30) b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        else @Suppress("DEPRECATION") b.setUserAuthenticationValidityDurationSeconds(-1)
        if (strongBox) b.setIsStrongBoxBacked(true)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(b.build()) }.generateKey()
    }

    private fun key(create: Boolean): SecretKey? {
        (ks().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return try { newKey(true) } catch (_: StrongBoxUnavailableException) { newKey(false) }
            catch (_: Exception) { newKey(false) }
    }

    fun deleteKey() { runCatching { ks().deleteEntry(ALIAS) }; runCatching { ks().deleteEntry(ALIAS_WEAK) } }

    private fun weakKey(create: Boolean): SecretKey? {
        (ks().getKey(ALIAS_WEAK, null) as? SecretKey)?.let { return it }
        if (!create) return null
        fun gen(sb: Boolean): SecretKey {
            val b = KeyGenParameterSpec.Builder(ALIAS_WEAK, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            if (sb) b.setIsStrongBoxBacked(true)
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(b.build()) }.generateKey()
        }
        return try { gen(true) } catch (_: Exception) { gen(false) }
    }

    /** Cipher for enabling (encrypt). Recreates the key so an old enrolment can't be reused. */
    // ---------------------------------------------------------------- fingerprint only
    /** FingerprintManager authenticates with the fingerprint sensor only (BiometricPrompt would also
     *  offer face unlock) and needs no system dialog, so the lock screen can stay just the logo. */
    @Suppress("DEPRECATION")
    fun fingerprintOnly(ctx: Context): android.hardware.fingerprint.FingerprintManager? = runCatching {
        if (!ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)) return null
        ctx.getSystemService(android.hardware.fingerprint.FingerprintManager::class.java)
            ?.takeIf { it.isHardwareDetected && it.hasEnrolledFingerprints() }
    }.getOrNull()

    interface Listener { fun ok(cipher: Cipher?); fun miss(); fun error(code: Int, msg: String) }

    /** Starts listening on the sensor. Returns a signal to stop it, or null if fingerprint-only isn't possible. */
    @Suppress("DEPRECATION")
    fun listen(ctx: Context, cipher: Cipher, weakMode: Boolean, l: Listener): CancellationSignal? {
        val fm = fingerprintOnly(ctx) ?: return null
        val cancel = CancellationSignal()
        return runCatching {
            fm.authenticate(if (weakMode) null else android.hardware.fingerprint.FingerprintManager.CryptoObject(cipher), cancel, 0,
                object : android.hardware.fingerprint.FingerprintManager.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: android.hardware.fingerprint.FingerprintManager.AuthenticationResult) =
                        l.ok(if (weakMode) cipher else r.cryptoObject?.cipher)
                    override fun onAuthenticationFailed() = l.miss()
                    override fun onAuthenticationError(code: Int, msg: CharSequence) {
                        if (code != android.hardware.fingerprint.FingerprintManager.FINGERPRINT_ERROR_CANCELED) {
                            android.util.Log.w("VoidDial", "fingerprint error $code $msg"); l.error(code, msg.toString())
                        }
                    }
                }, null)
            cancel
        }.onFailure { fail("listen", it) }.getOrNull()
    }

    /** Last failure, shown to the user (null after success / cancel). */
    @Volatile var lastError: String? = null
    private fun fail(where: String, e: Throwable) { lastError = "$where: ${e.javaClass.simpleName} ${e.message ?: ""}".trim(); android.util.Log.w("VoidDial", lastError, e) }

    fun encryptCipher(weakMode: Boolean = false): Cipher? = runCatching {
        deleteKey()
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, if (weakMode) weakKey(true) else key(true)) }
    }.onFailure { fail("key", it) }.getOrNull()

    sealed class Init { class Ok(val cipher: Cipher) : Init(); object Invalidated : Init(); object Missing : Init() }

    fun decryptCipher(iv: ByteArray, weakMode: Boolean = false): Init = try {
        val k = (if (weakMode) weakKey(false) else key(false)) ?: return Init.Missing
        Init.Ok(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) })
    } catch (_: KeyPermanentlyInvalidatedException) { deleteKey(); Init.Invalidated }
    catch (_: Exception) { Init.Missing }

    /** Shows the system fingerprint dialog bound to [cipher]; the cipher is usable only on success. */
    /** True when the system prompt can offer the phone's own PIN as well (Android 11+, strong key, screen lock set). */
    fun deviceCredential(ctx: Context, weakMode: Boolean): Boolean = Build.VERSION.SDK_INT >= 30 && !weakMode &&
        ctx.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true

    fun prompt(activity: Activity, title: String, negative: String, cipher: Cipher, weakMode: Boolean = false, maxFails: Int = 3,
               device: Boolean = false, onResult: (Cipher?) -> Unit) {
        lastError = null
        val cancel = CancellationSignal()
        var fails = 0
        var done = false
        val finish: (Cipher?) -> Unit = { c -> if (!done) { done = true; onResult(c) } }
        val exec = activity.mainExecutor
        val b = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setConfirmationRequired(false)
        // With the phone's PIN allowed the system draws its own "Use PIN" button (no negative button then).
        if (!device) b.setNegativeButton(negative, exec) { _, _ -> finish(null) }
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(
            if (weakMode) BiometricManager.Authenticators.BIOMETRIC_WEAK
            else if (device) BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            else BiometricManager.Authenticators.BIOMETRIC_STRONG)
        val cb = object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = finish(if (weakMode) cipher else r.cryptoObject?.cipher)
                    override fun onAuthenticationError(code: Int, msg: CharSequence) {
                        // user cancel / negative button are not errors worth showing
                        lastError = if (code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) null else "$msg ($code)"
                        lastError?.let { android.util.Log.w("VoidDial", "prompt error $it") }
                        finish(null)
                    }
                    // Finger not recognised: after a few tries go straight to the passcode.
                    override fun onAuthenticationFailed() { if (!device && ++fails >= maxFails) { cancel.cancel(); finish(null) } }
                }
        runCatching {
            if (weakMode) b.build().authenticate(cancel, exec, cb)
            else b.build().authenticate(BiometricPrompt.CryptoObject(cipher), cancel, exec, cb)
        }.onFailure { fail("prompt", it); finish(null) }
    }
}
