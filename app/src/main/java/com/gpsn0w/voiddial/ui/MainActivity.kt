package com.gpsn0w.voiddial.ui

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
import com.gpsn0w.voiddial.core.Mode
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Session
import com.gpsn0w.voiddial.core.Vault

class MainActivity : ComponentActivity() {
    private var stoppedAt = 0L
    private val pendingNumber = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        harden()
        handle(intent)
        val vault = Vault(this)
        setContent {
            VoidTheme {
                val mode by Session.mode.collectAsState()
                var exists by remember { mutableStateOf(vault.exists()) }
                when {
                    !exists -> SetupScreen(vault) { exists = true }
                    mode == Mode.LOCKED -> LockScreen(vault)
                    else -> HomeScreen(vault, decoy = mode == Mode.DECOY, pendingNumber)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        val d = i?.data ?: return
        if (d.scheme == "tel") pendingNumber.value = d.schemeSpecificPart
    }

    override fun onStop() { super.onStop(); stoppedAt = SystemClock.elapsedRealtime() }

    override fun onStart() {
        super.onStart()
        if (stoppedAt > 0 && Session.mode.value != Mode.LOCKED) {
            val away = (SystemClock.elapsedRealtime() - stoppedAt) / 1000
            if (away >= Prefs(this).autoLockSec) VoidApp.lockNow(this)
        }
    }
}
