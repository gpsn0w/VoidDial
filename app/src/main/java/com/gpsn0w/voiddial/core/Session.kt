package com.gpsn0w.voiddial.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.PrivateKey

enum class Mode { LOCKED, REAL, DECOY }

/** In-memory unlock state. The private key only lives here, and only while unlocked. */
object Session {
    private val _mode = MutableStateFlow(Mode.LOCKED)
    val mode: StateFlow<Mode> = _mode
    @Volatile var privateKey: PrivateKey? = null
        private set

    fun enterReal(k: PrivateKey) { privateKey = k; emergency.value = false; _mode.value = Mode.REAL }
    fun enterDecoy() { privateKey = null; Vault.dropCache(); emergency.value = false; _mode.value = Mode.DECOY }
    /** "Emergency call" from the lock screen: only the keypad, no contacts and no history. */
    val emergency = MutableStateFlow(false)
    fun enterEmergency() { privateKey = null; emergency.value = true; _mode.value = Mode.DECOY }
    fun lock() {
        privateKey = null
        Vault.dropCache()
        emergency.value = false
        _mode.value = Mode.LOCKED
        System.gc()
    }
    val isReal get() = _mode.value == Mode.REAL
}
