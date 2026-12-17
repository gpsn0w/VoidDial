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
    private fun ks() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun available(ctx: Context): Boolean = runCatching {
        val bm = ctx.getSystemService(BiometricManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        else @Suppress("DEPRECATION") bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    private fun newKey(strongBox: Boolean): SecretKey {
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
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

    fun deleteKey() { runCatching { ks().deleteEntry(ALIAS) } }

    /** Cipher for enabling (encrypt). Recreates the key so an old enrolment can't be reused. */
    fun encryptCipher(): Cipher? = runCatching {
        deleteKey()
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(true)) }
    }.getOrNull()

    sealed class Init { class Ok(val cipher: Cipher) : Init(); object Invalidated : Init(); object Missing : Init() }

    fun decryptCipher(iv: ByteArray): Init = try {
        val k = key(false) ?: return Init.Missing
        Init.Ok(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) })
    } catch (_: KeyPermanentlyInvalidatedException) { deleteKey(); Init.Invalidated }
    catch (_: Exception) { Init.Missing }

    /** Shows the system fingerprint dialog bound to [cipher]; the cipher is usable only on success. */
    fun prompt(activity: Activity, title: String, negative: String, cipher: Cipher, maxFails: Int = 3, onResult: (Cipher?) -> Unit) {
        val cancel = CancellationSignal()
        var fails = 0
        var done = false
        val finish: (Cipher?) -> Unit = { c -> if (!done) { done = true; onResult(c) } }
        val exec = activity.mainExecutor
        val b = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setNegativeButton(negative, exec) { _, _ -> finish(null) }
            .setConfirmationRequired(false)
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        runCatching {
            b.build().authenticate(BiometricPrompt.CryptoObject(cipher), cancel, exec,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = finish(r.cryptoObject?.cipher)
                    override fun onAuthenticationError(code: Int, msg: CharSequence) = finish(null)
                    // Finger not recognised: after a few tries go straight to the passcode.
                    override fun onAuthenticationFailed() { if (++fails >= maxFails) { cancel.cancel(); finish(null) } }
                })
        }.onFailure { finish(null) }
    }
}
