package com.gpsn0w.voiddial.ui

import android.app.Activity
import android.widget.Toast
import com.gpsn0w.voiddial.core.Biometric
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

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
    Biometric.prompt(act, tr("Confirm fingerprint", "Потвърди отпечатъка"), tr("Cancel", "Отказ"), cipher, weakMode,
        device = Biometric.deviceCredential(act, weakMode)) { c ->
        val ok = c != null && vault.enableBiometric(c, weakMode)
        if (!ok) {
            Biometric.deleteKey()
            Biometric.lastError?.let { Toast.makeText(act, tr("Fingerprint not enabled: ", "Отпечатъкът не е включен: ") + it, Toast.LENGTH_LONG).show() }
        } else Toast.makeText(act, tr("Fingerprint unlock is on", "Отключването с отпечатък е включено"), Toast.LENGTH_SHORT).show()
        onDone(ok)
    }
}

/**
 * Turns on fingerprint unlock with the sensor only (no face, no system sheet): our own dialog,
 * the user touches the sensor, the vault key is sealed under the fingerprint-bound Keystore key.
 * Falls back to the system prompt on phones where fingerprint-only isn't available.
 */
@androidx.compose.runtime.Composable
fun FingerprintSetupDialog(vault: Vault, onDone: (Boolean) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var msg by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(tr("Touch the fingerprint sensor", "Докосни сензора за отпечатък")) }
    var bad by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val fpOnly = androidx.compose.runtime.remember { Biometric.fingerprintOnly(ctx) != null }
    androidx.compose.runtime.DisposableEffect(Unit) {
        var signal: android.os.CancellationSignal? = null
        Biometric.problem(ctx)?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); onDone(false) }
            ?: if (!fpOnly) {
                (ctx as? Activity)?.let { enableFingerprint(it, vault, onDone) } ?: onDone(false)
            } else {
                val weakMode = !Biometric.strong(ctx)
                val cipher = Biometric.encryptCipher(weakMode)
                if (cipher == null) {
                    Toast.makeText(ctx, tr("Couldn't create the fingerprint key: ", "Не успях да създам ключ за отпечатъка: ") + (Biometric.lastError ?: "?"), Toast.LENGTH_LONG).show()
                    onDone(false)
                } else signal = Biometric.listen(ctx, cipher, weakMode, object : Biometric.Listener {
                    override fun ok(cipher: javax.crypto.Cipher?) {
                        val done = cipher != null && vault.enableBiometric(cipher, weakMode)
                        if (done) Toast.makeText(ctx, tr("Fingerprint unlock is on", "Отключването с пръст е включено"), Toast.LENGTH_SHORT).show()
                        else Biometric.deleteKey()
                        onDone(done)
                    }
                    override fun miss() { bad = true; msg = tr("Not recognised — try again", "Не е разпознат — опитай пак") }
                    override fun error(code: Int, msg: String) {
                        Biometric.deleteKey(); Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show(); onDone(false)
                    }
                })
            }
        onDispose { signal?.cancel() }
    }
    if (fpOnly) androidx.compose.material3.AlertDialog(
        onDismissRequest = { Biometric.deleteKey(); onDone(false) },
        containerColor = VD.Surface,
        icon = { androidx.compose.material3.Icon(VIcons.Fingerprint, null, tint = if (bad) VD.Red else VD.Accent, modifier = androidx.compose.ui.Modifier.size(56.dp)) },
        title = { androidx.compose.material3.Text(tr("Fingerprint unlock", "Отключване с пръст")) },
        text = { androidx.compose.material3.Text(msg, color = if (bad) VD.Red else VD.Muted) },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = { Biometric.deleteKey(); onDone(false) }) { androidx.compose.material3.Text(tr("Cancel", "Отказ")) } }
    )
}
