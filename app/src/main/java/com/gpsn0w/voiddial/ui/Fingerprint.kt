package com.gpsn0w.voiddial.ui

import android.app.Activity
import android.widget.Toast
import com.gpsn0w.voiddial.core.Biometric
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr

/** Turns on fingerprint unlock: system prompt, then the vault key is sealed under the fingerprint key. */
fun enableFingerprint(act: Activity, vault: Vault, onDone: (Boolean) -> Unit) {
    Biometric.problem(act)?.let { Toast.makeText(act, it, Toast.LENGTH_LONG).show(); onDone(false); return }
    Biometric.lastError = null
    val weakMode = !Biometric.strong(act)
    val cipher = Biometric.encryptCipher(weakMode)
    if (cipher == null) {
        Toast.makeText(act, tr("Couldn't create the fingerprint key: ", "Не успях да създам ключ за отпечатъка: ") + (Biometric.lastError ?: "?"), Toast.LENGTH_LONG).show()
        onDone(false); return
    }
    Biometric.prompt(act, tr("Confirm fingerprint", "Потвърди отпечатъка"), tr("Cancel", "Отказ"), cipher, weakMode) { c ->
        val ok = c != null && vault.enableBiometric(c, weakMode)
        if (!ok) {
            Biometric.deleteKey()
            Biometric.lastError?.let { Toast.makeText(act, tr("Fingerprint not enabled: ", "Отпечатъкът не е включен: ") + it, Toast.LENGTH_LONG).show() }
        } else Toast.makeText(act, tr("Fingerprint unlock is on", "Отключването с отпечатък е включено"), Toast.LENGTH_SHORT).show()
        onDone(ok)
    }
}
