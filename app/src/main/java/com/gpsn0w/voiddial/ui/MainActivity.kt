package com.gpsn0w.voiddial.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gpsn0w.voiddial.VoidApp
import androidx.compose.ui.input.pointer.pointerInput
import com.gpsn0w.voiddial.core.Mode
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Session
import com.gpsn0w.voiddial.core.Vault

class MainActivity : ComponentActivity() {
    private var stoppedAt = 0L
    private val pendingNumber = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug builds only: log what this phone can do for call translation (started from adb).
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && intent?.getBooleanExtra("vdprobe", false) == true)
            com.gpsn0w.voiddial.assist.TranslateProbe.run(this, download = intent?.getBooleanExtra("vdmldl", false) == true)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        harden()
        handle(intent)
        val vault = Vault(this)
        SetupFlow.init(Prefs(this))
        setContent {
            VoidTheme {
                val mode by Session.mode.collectAsState()
                var exists by remember { mutableStateOf(vault.exists()) }
                val setup by SetupFlow.show
                when {
                    !exists -> SetupScreen(vault) { exists = true }
                    // Lock protection switched off in Settings: open straight away.
                    mode == Mode.LOCKED && vault.hasNoLock() -> {
                        androidx.compose.runtime.LaunchedEffect(Unit) { if (!vault.unlockNoLock()) vault.disableNoLock() }
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(com.gpsn0w.voiddial.ui.VD.Bg))
                    }
                    mode == Mode.LOCKED -> LockScreen(vault)
                    // Step-by-step setup: only in the real vault, never in the decoy.
                    mode == Mode.REAL && setup -> TapGuard(mode) { SetupWizard(vault) }
                    else -> TapGuard(mode) { HomeScreen(vault, decoy = mode == Mode.DECOY, pendingNumber) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        // Debug builds only: "--es vdsay <text>" types into the call translator (adb can't type Cyrillic).
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            i?.getStringExtra("vdsay")?.let { com.gpsn0w.voiddial.assist.LiveTranslate.sayTyped(it); return }
        if (i?.action == com.gpsn0w.voiddial.call.Notifications.ACTION_SHOW_RECENTS) {
            com.gpsn0w.voiddial.call.CallActionReceiver.clearMissed(this); pendingNumber.value = RECENTS; return
        }
        val d = i?.data ?: return
        if (d.scheme == "tel") pendingNumber.value = d.schemeSpecificPart
    }

    override fun onStop() { super.onStop(); stoppedAt = SystemClock.elapsedRealtime() }

    override fun onStart() {
        super.onStart()
        if (stoppedAt > 0 && Session.mode.value != Mode.LOCKED && !com.gpsn0w.voiddial.call.CallManager.busy) {
            // Time spent in a call doesn't count as being away.
            val from = maxOf(stoppedAt, com.gpsn0w.voiddial.call.CallManager.lastCallEnd)
            val away = (SystemClock.elapsedRealtime() - from) / 1000
            if (away >= Prefs(this).autoLockSec) VoidApp.lockNow(this)
        }
    }
}

/** Sent through pendingNumber to open the Recents tab (from the missed-call notification). */
const val RECENTS = "#recents"

/**
 * Right after unlocking, taps meant for the lock screen must not land on the list behind it
 * (a tap on a recent call dials it). Touches are swallowed for a moment after every unlock.
 */
@androidx.compose.runtime.Composable
private fun TapGuard(mode: Mode, content: @androidx.compose.runtime.Composable () -> Unit) {
    var guard by remember(mode) { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(mode) { kotlinx.coroutines.delay(700); guard = false }
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
        content()
        if (guard) androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() } }
            }
        )
    }
}
