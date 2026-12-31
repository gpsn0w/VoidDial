package com.gpsn0w.voiddial.call

import com.gpsn0w.voiddial.core.tr
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gpsn0w.voiddial.core.Session
import com.gpsn0w.voiddial.assist.AssistScreen
import com.gpsn0w.voiddial.assist.VoiceAssistant
import androidx.compose.runtime.mutableStateOf
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.ui.CallControls
import com.gpsn0w.voiddial.ui.CallScreen
import com.gpsn0w.voiddial.ui.VoidTheme
import com.gpsn0w.voiddial.ui.fmtDuration
import com.gpsn0w.voiddial.ui.harden
import kotlinx.coroutines.delay

class InCallActivity : ComponentActivity() {
    private var prox: com.gpsn0w.voiddial.ui.Proximity? = null
    private val names = HashMap<String, Pair<String?, Boolean>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        harden()
        val vault = Vault(this)
        val proximity = com.gpsn0w.voiddial.ui.Proximity(this).also { prox = it }
        setContent {
            VoidTheme {
                val calls by CallManager.calls.collectAsState()
                val audio by CallManager.audio.collectAsState()
                val recording by CallManager.recording.collectAsState()
                val screening by CallManager.screening.collectAsState()
                var voicePanel by remember { mutableStateOf(false) }
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }

                // Optional note after a call that was really talked on (not one the assistant handled).
                var talkedWith by remember { mutableStateOf<String?>(null) }
                var noteFor by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(calls.isEmpty()) {
                    if (calls.isEmpty()) {
                        val n = talkedWith
                        if (n != null && com.gpsn0w.voiddial.core.Prefs(this@InCallActivity).callNotes) noteFor = n
                        else { delay(700); finishAndRemoveTask() }
                    }
                }
                noteFor?.let { n ->
                    val (nm, _) = names.getOrPut(n) { resolveName(vault, n) }
                    com.gpsn0w.voiddial.ui.CallNoteScreen(nm ?: n.ifBlank { tr("Unknown", "Неизвестен") },
                        onSave = { text ->
                            if (text.isNotBlank()) vault.appendLog(com.gpsn0w.voiddial.core.PrivateLogEntry(com.gpsn0w.voiddial.core.LogKind.NOTE, n, System.currentTimeMillis(), note = text.trim().take(500)))
                            finishAndRemoveTask()
                        },
                        onSkip = { finishAndRemoveTask() })
                    return@VoidTheme
                }

                // Conference members are shown through their conference, not one by one.
                val top = calls.filter { it.call.parent == null }
                val cur = top.firstOrNull { it.state == Call.STATE_RINGING }
                    ?: top.firstOrNull { it.state == Call.STATE_ACTIVE }
                    ?: top.firstOrNull()
                val second = top.firstOrNull { it !== cur && it.state != Call.STATE_DISCONNECTED }
                val number = cur?.number ?: ""
                LaunchedEffect(cur?.state, number, screening) { if (cur?.state == Call.STATE_ACTIVE && !screening && number.isNotBlank()) talkedWith = number }
                val (name, isPrivate) = names.getOrPut(number) { resolveName(vault, number) }
                val status = when (cur?.state) {
                    null, Call.STATE_DISCONNECTED -> tr("Call ended", "Разговорът приключи")
                    Call.STATE_RINGING -> tr("Incoming call", "Входящо обаждане")
                    Call.STATE_DIALING, Call.STATE_CONNECTING -> tr("Calling…", "Набиране…")
                    Call.STATE_HOLDING -> tr("On hold", "Задържан")
                    Call.STATE_ACTIVE -> fmtDuration(((now - cur.connectedAt).coerceAtLeast(0)) / 1000)
                    else -> tr("Connecting…", "Свързване…")
                }
                @Suppress("DEPRECATION")
                val controls = CallControls(
                    muted = audio?.isMuted == true,
                    speaker = audio?.route == CallAudioState.ROUTE_SPEAKER,
                    held = cur?.state == Call.STATE_HOLDING,
                    recording = recording,
                    canRecord = cur?.state == Call.STATE_ACTIVE,
                    canHold = cur?.state == Call.STATE_ACTIVE || cur?.state == Call.STATE_HOLDING,
                    hasBluetooth = (audio?.supportedRouteMask ?: 0) and CallAudioState.ROUTE_BLUETOOTH != 0,
                    bluetooth = audio?.route == CallAudioState.ROUTE_BLUETOOTH,
                )
                // Screen off at the ear: only for a live call on the earpiece (not ringing, not speaker,
                // headset or Bluetooth, and not while the assistant is talking through the speaker).
                val atEar = cur != null && cur.state in setOf(Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_ACTIVE, Call.STATE_HOLDING) &&
                    audio?.route == CallAudioState.ROUTE_EARPIECE && !screening && !voicePanel
                LaunchedEffect(atEar) { proximity.set(atEar) }
                val isConf = cur?.call?.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true
                val title = if (isConf) tr("Conference call", "Конферентен разговор") + " (${cur.call.children.size})"
                    else name ?: number.ifBlank { tr("Unknown", "Неизвестен") }
                val otherLabel = second?.let { s ->
                    val (n2, _) = names.getOrPut(s.number) { resolveName(vault, s.number) }
                    (n2 ?: s.number.ifBlank { tr("Unknown", "Неизвестен") }) + " · " + when (s.state) {
                        Call.STATE_HOLDING -> tr("on hold", "задържан")
                        Call.STATE_RINGING -> tr("calling", "звъни")
                        Call.STATE_ACTIVE -> tr("active", "активен")
                        else -> tr("connecting", "свързване")
                    }
                }
                val canMerge = cur != null && second != null && cur.state == Call.STATE_ACTIVE &&
                    (second.call in cur.call.conferenceableCalls || cur.call.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true)
                if ((screening || voicePanel) && cur?.state == Call.STATE_ACTIVE) {
                    AssistScreen(
                        title = title, status = status, screening = screening,
                        onTakeOver = { CallManager.service?.takeOver(); voicePanel = false },
                        onClose = { VoiceAssistant.stopListening(); voicePanel = false },
                        onHangUp = { cur.let { CallManager.hangup(it.call) } },
                    )
                    return@VoidTheme
                }
                CallScreen(
                    title = title,
                    subtitle = if (name != null && !isPrivate) number else null,
                    status = status,
                    isPrivate = isPrivate,
                    ringing = cur?.state == Call.STATE_RINGING,
                    controls = controls,
                    onAnswer = { cur?.let { CallManager.answer(it.call) } },
                    onDecline = { cur?.let { CallManager.hangup(it.call) } ?: finishAndRemoveTask() },
                    onMute = { CallManager.setMuted(!controls.muted) },
                    onSpeaker = {
                        if (!controls.hasBluetooth) CallManager.setSpeaker(!controls.speaker)
                        else CallManager.setRoute(when {
                            controls.bluetooth -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
                            controls.speaker -> CallAudioState.ROUTE_BLUETOOTH
                            else -> CallAudioState.ROUTE_SPEAKER
                        })
                    },
                    onHold = { cur?.let { CallManager.hold(it.call, !controls.held) } },
                    onRecord = { CallManager.toggleRecording() },
                    onDtmf = { ch -> cur?.let { CallManager.dtmf(it.call, ch) } },
                    onReply = if (cur?.state == Call.STATE_RINGING && cur.call.details?.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT) == true)
                        { text: String -> cur.call.reject(true, text) } else null,
                    other = otherLabel,
                    onSwap = if (second != null && cur?.state == Call.STATE_ACTIVE && second.state == Call.STATE_HOLDING) {
                        { second.call.unhold() } // Telecom puts the active call on hold itself
                    } else null,
                    onMerge = if (canMerge) {
                        { runCatching { val a = cur ?: return@runCatching; val b = second ?: return@runCatching
                            if (b.call in a.call.conferenceableCalls) a.call.conference(b.call) else a.call.mergeConference() } }
                    } else null,
                    onTranslate = {
                        if (com.gpsn0w.voiddial.assist.LiveTranslate.active.value) com.gpsn0w.voiddial.assist.LiveTranslate.stop()
                        else com.gpsn0w.voiddial.assist.LiveTranslate.start(this@InCallActivity)?.let {
                            android.widget.Toast.makeText(this@InCallActivity, it, android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    onTranscribe = {
                        val t = com.gpsn0w.voiddial.assist.Transcriber
                        if (t.active.value) {
                            if (t.stop()) android.widget.Toast.makeText(this@InCallActivity, tr("Call text saved in the Vault", "Текстът е запазен в Сейфа"), android.widget.Toast.LENGTH_SHORT).show()
                        } else t.start(this@InCallActivity, number)?.let {
                            android.widget.Toast.makeText(this@InCallActivity, it, android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    onVoice = {
                        VoiceAssistant.init(this@InCallActivity)
                        if (!controls.speaker) CallManager.setSpeaker(true)
                        voicePanel = true
                    },
                )
            }
        }
    }

    /** Vault names are only revealed while unlocked; otherwise vault numbers show as "Private contact". */
    private fun resolveName(vault: Vault, number: String): Pair<String?, Boolean> {
        if (number.isBlank()) return null to false
        if (vault.isVaultNumber(number)) {
            return ((if (Session.isReal) vault.nameFor(number) else null) ?: tr("Private contact", "Личен контакт")) to true
        }
        val sys = runCatching {
            contentResolver.query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return sys to false
    }

    override fun onDestroy() { prox?.set(false); super.onDestroy() }
}
