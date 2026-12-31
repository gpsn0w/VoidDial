package com.gpsn0w.voiddial.call

import com.gpsn0w.voiddial.core.tr
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.assist.VoiceAssistant
import com.gpsn0w.voiddial.core.LogKind
import com.gpsn0w.voiddial.core.PrivateLogEntry
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import com.gpsn0w.voiddial.core.Vault

class VoidInCallService : InCallService() {
    private val main = Handler(Looper.getMainLooper())
    private val callbacks = HashMap<Call, Call.Callback>()
    private val started = HashMap<Call, Long>()
    private val autoRecordDone = HashSet<Call>()
    private val screened = HashSet<Call>()
    private val greeted = HashSet<Call>()

    /** Unknown or hidden callers only: never vault contacts or people in the address book. */
    private fun shouldScreen(call: Call, number: String): Boolean {
        if (Prefs(this).screenMode == 0 || calls.size > 1) return false
        val vault = Vault(this)
        if (vault.isVaultNumber(number)) return false
        val hidden = number.isBlank() || call.details?.handlePresentation == TelecomManager.PRESENTATION_RESTRICTED
        return hidden || !inContacts(number)
    }

    private fun inContacts(number: String): Boolean = runCatching {
        contentResolver.query(
            Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(ContactsContract.PhoneLookup._ID), null, null, null
        )?.use { it.count > 0 } ?: false
    }.getOrDefault(true)

    /** User takes the call back from the assistant. */
    fun takeOver() {
        VoiceAssistant.stopListening(); VoiceAssistant.stopSpeaking()
        CallManager.setScreening(false)
        CallManager.setSpeaker(false)
        showCallNotification()
    }

    override fun onCreate() { super.onCreate(); CallManager.service = this }
    override fun onDestroy() { CallManager.service = null; super.onDestroy() }

    /** Vault names only while unlocked; otherwise the address-book name, else the number. */
    private fun label(number: String): String {
        val vault = Vault(this)
        if (vault.isVaultNumber(number))
            return (if (com.gpsn0w.voiddial.core.Session.isReal) vault.nameFor(number) else null) ?: tr("Private contact", "Личен контакт")
        return com.gpsn0w.voiddial.ui.Phone.contactName(this, number) ?: number.ifBlank { tr("Unknown", "Неизвестен") }
    }

    /**
     * One foreground notification for the whole call (incoming → ongoing). A call-style notification
     * that isn't from a foreground service can be silently refused by Android, which is how incoming
     * calls sometimes showed nothing.
     */
    private fun showCallNotification() {
        val c = calls.firstOrNull { it.state == Call.STATE_RINGING }
            ?: calls.firstOrNull { it.state == Call.STATE_ACTIVE }
            ?: calls.firstOrNull() ?: return
        val number = CallManager.number(c)
        if (c in screened && CallManager.screening.value) return // the assistant has its own notification
        val ringing = c.state == Call.STATE_RINGING
        val n = if (ringing) Notifications.incomingNotification(this, label(number))
            else Notifications.ongoingNotification(this, label(number), c.details?.connectTimeMillis?.takeIf { it > 0 } ?: 0L)
        val id = if (ringing) Notifications.ID_INCOMING else Notifications.ID_ONGOING
        val ok = runCatching {
            androidx.core.app.ServiceCompat.startForeground(this, id, n,
                if (android.os.Build.VERSION.SDK_INT >= 30) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL else 0)
        }.onFailure { android.util.Log.w("VoidDial", "call notification as foreground failed", it) }.isSuccess
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (!ok) runCatching { nm.notify(id, n) }
        nm.cancel(if (ringing) Notifications.ID_ONGOING else Notifications.ID_INCOMING)
        // Ringing while the phone is in use and heads-up was refused: bring the call screen up anyway.
        // Ringing while VoidDial itself is open: show the full call screen (heads-up would hide under it).
        val inFront = runCatching { android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
            .importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND }.getOrDefault(false)
        if (ringing && (!ok || inFront)) runCatching { startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun onCallAdded(call: Call) {
        started[call] = System.currentTimeMillis()
        var lastNumber = CallManager.number(call)
        val cb = object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) = onState(c, state)
            override fun onDetailsChanged(c: Call, d: Call.Details) {
                CallManager.refresh(calls)
                // The number / caller ID can arrive after the call does: update the name shown.
                val n = CallManager.number(c)
                if (n != lastNumber) { lastNumber = n; showCallNotification() }
            }
        }
        callbacks[call] = cb
        call.registerCallback(cb)
        CallManager.refresh(calls)
        val number = CallManager.number(call)
        showCallNotification()
        if (call.state == Call.STATE_RINGING) {
            if (shouldScreen(call, number)) {
                VoiceAssistant.init(this)
                screened += call
                main.postDelayed({
                    if (call.state == Call.STATE_RINGING) {
                        CallManager.setScreening(true)
                        CallManager.answer(call)
                        Notifications.screening(this, label(number))
                        // Foreground while the assistant talks, so Android does not mute its audio.
                        runCatching {
                            androidx.core.app.ServiceCompat.startForeground(this, Notifications.ID_ONGOING,
                                Notifications.screeningNotification(this, label(number)),
                                if (android.os.Build.VERSION.SDK_INT >= 30) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL else 0)
                        }
                    } else screened -= call
                }, Prefs(this).screenDelaySec * 1000L)
            }
        } else {
            startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun onState(c: Call, state: Int) {
        CallManager.refresh(calls)
        if (state != Call.STATE_DISCONNECTED && state != Call.STATE_ACTIVE) showCallNotification()
        val number = CallManager.number(c)
        if (state == Call.STATE_ACTIVE) {
            if (c in screened && CallManager.screening.value) Notifications.screening(this, label(number))
            else showCallNotification()
            if (c in screened && CallManager.screening.value && c !in greeted) {
                greeted += c
                CallManager.setSpeaker(true)
                val p = Prefs(this)
                main.postDelayed({
                    VoiceAssistant.speak(this, p.greeting.ifBlank { VoiceAssistant.defaultGreeting() })
                    VoiceAssistant.startListening()
                }, 900)
            }
            if (c !in autoRecordDone) {
                autoRecordDone += c
                val p = Prefs(this)
                val want = p.autoRecord == 2 || (p.autoRecord == 1 && Vault(this).isVaultNumber(number))
                if (want && !p.recBlocked && !CallManager.recording.value) RecorderService.start(this, number)
                // Text record of every call, if chosen (not while the assistant screens the call).
                if (p.transcribeAuto && c !in screened && !CallManager.screening.value && !com.gpsn0w.voiddial.assist.Transcriber.active.value)
                    main.postDelayed({ if (c.state == Call.STATE_ACTIVE) com.gpsn0w.voiddial.assist.Transcriber.start(this, number) }, 800)
            }
        }
    }

    override fun onCallRemoved(call: Call) {
        callbacks.remove(call)?.let { call.unregisterCallback(it) }
        autoRecordDone.remove(call)
        val number = CallManager.number(call)
        val since = started.remove(call) ?: System.currentTimeMillis()
        greeted.remove(call)
        if (calls.isEmpty()) com.gpsn0w.voiddial.assist.LiveTranslate.stop()
        if (calls.isEmpty() && com.gpsn0w.voiddial.assist.Transcriber.stop())
            android.widget.Toast.makeText(this, com.gpsn0w.voiddial.core.tr("Call text saved in the Vault", "Текстът на разговора е запазен в Сейфа"), android.widget.Toast.LENGTH_SHORT).show()
        if (screened.remove(call) || CallManager.screening.value || VoiceAssistant.transcript.value.isNotEmpty()) {
            val heard = VoiceAssistant.endCall()
            if (CallManager.screening.value || heard.isNotEmpty()) {
                Vault(this).appendLog(PrivateLogEntry(LogKind.SCREENED, number, since, (System.currentTimeMillis() - since) / 1000, heard))
            }
            CallManager.setScreening(false)
            runCatching { androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE) }
        }
        CallManager.refresh(calls)
        if (calls.isNotEmpty()) showCallNotification()
        if (calls.isEmpty()) {
            runCatching { androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE) }
            VoiceAssistant.restoreVolume()
            RecorderService.stop(this)
            Notifications.clearCall(this)
        }
        val p = Prefs(this)
        val ghost = p.ghostLog == 2 || (p.ghostLog == 1 && Vault(this).isVaultNumber(number))
        val purge = p.purgeDays
        // Telecom writes the system call log asynchronously; give it a moment, then scrub.
        main.postDelayed({
            Thread {
                if (ghost) CallLogTools.ghost(this, number, since)
                CallLogTools.purgeOlderThan(this, purge)
            }.start()
        }, 2500)
    }

    override fun onCallAudioStateChanged(s: CallAudioState?) { CallManager.setAudio(s) }

    fun toggleRecording() {
        if (CallManager.recording.value) RecorderService.stop(this)
        else CallManager.primary?.let { RecorderService.start(this, it.number) }
    }
}
