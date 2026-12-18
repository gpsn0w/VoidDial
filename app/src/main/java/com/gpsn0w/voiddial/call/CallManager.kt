package com.gpsn0w.voiddial.call

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CallUi(
    val call: Call,
    val number: String,
    val state: Int,
    val connectedAt: Long,
    val incoming: Boolean,
)

/** Single source of truth for live calls, shared by the InCallService and the in-call UI. */
object CallManager {
    private val _calls = MutableStateFlow<List<CallUi>>(emptyList())
    val calls: StateFlow<List<CallUi>> = _calls
    private val _audio = MutableStateFlow<CallAudioState?>(null)
    val audio: StateFlow<CallAudioState?> = _audio
    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording

    /** True while the assistant is screening the call (the user has not taken over yet). */
    private val _screening = MutableStateFlow(false)
    val screening: StateFlow<Boolean> = _screening
    fun setScreening(b: Boolean) { _screening.value = b }

    @Volatile var service: VoidInCallService? = null

    fun number(call: Call): String =
        call.details?.handle?.schemeSpecificPart ?: ""

    /** A real or fake call is on: the vault must not lock underneath it (the screen goes off at the ear). */
    @Volatile var fakeCallActive = false
    val busy get() = _calls.value.isNotEmpty() || fakeCallActive
    /** When the last call ended (elapsedRealtime) — auto-lock counts away-time from here, not from the call start. */
    @Volatile var lastCallEnd = 0L
    fun callEnded() { lastCallEnd = android.os.SystemClock.elapsedRealtime() }

    @Suppress("DEPRECATION")
    fun refresh(all: List<Call>) {
        if (all.isEmpty() && _calls.value.isNotEmpty()) callEnded()
        val old = _calls.value.associateBy { it.call }
        _calls.value = all.map { c ->
            val st = c.state
            val prev = old[c]
            val connected = prev?.connectedAt?.takeIf { it > 0 }
                ?: if (st == Call.STATE_ACTIVE) (c.details?.connectTimeMillis?.takeIf { it > 0 } ?: System.currentTimeMillis()) else 0L
            CallUi(c, number(c), st, connected, prev?.incoming ?: (st == Call.STATE_RINGING))
        }
    }

    fun setAudio(s: CallAudioState?) { _audio.value = s }
    fun setRecording(b: Boolean) { _recording.value = b }

    val primary: CallUi?
        get() = _calls.value.firstOrNull { it.state == Call.STATE_RINGING }
            ?: _calls.value.firstOrNull { it.state == Call.STATE_ACTIVE }
            ?: _calls.value.firstOrNull()

    fun answer(c: Call) = c.answer(VideoProfile.STATE_AUDIO_ONLY)
    fun hangup(c: Call) = if (c.state == Call.STATE_RINGING) c.reject(false, null) else c.disconnect()
    fun hold(c: Call, on: Boolean) = if (on) c.hold() else c.unhold()
    fun dtmf(c: Call, ch: Char) { c.playDtmfTone(ch); c.stopDtmfTone() }

    @Suppress("DEPRECATION")
    fun setMuted(m: Boolean) = service?.setMuted(m)

    @Suppress("DEPRECATION")
    fun setRoute(route: Int) = service?.setAudioRoute(route)
    fun setSpeaker(on: Boolean) = service?.setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)

    fun toggleRecording() = service?.toggleRecording()
}
