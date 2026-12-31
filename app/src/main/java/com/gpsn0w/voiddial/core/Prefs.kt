package com.gpsn0w.voiddial.core

import android.content.Context
import android.content.SharedPreferences

/** Non-secret settings that must be readable while the vault is locked (blocking, recording...). */
class Prefs(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("vd", Context.MODE_PRIVATE)

    /** 0 = off, 1 = vault contacts only, 2 = every call */
    var autoRecord by IntPref("auto_record", 0)
    /** 0 = off, 1 = vault contacts only, 2 = every call — removes calls from system log, keeps them encrypted */
    var ghostLog by IntPref("ghost_log", 1)
    var speakerFallback by BoolPref("speaker_fallback", true)
    /** Android silenced the microphone during the last call recording (stock Android 10+ blocks it). */
    var recBlocked by BoolPref("rec_blocked", false)
    /** Tab VoidDial opens on: 0 = favourites & recents, 1 = keypad, 3 = contacts (2 = old recents tab, same as 0) */
    var startTab by IntPref("start_tab", 0)
    /** Days after which entries are deleted from the system call log (0 = never) */
    var purgeDays by IntPref("purge_days", 0)
    var blockHidden by BoolPref("block_hidden", false)
    var blockUnknown by BoolPref("block_unknown", false)
    var blockPrefixes by StrPref("block_prefixes", "")
    /** Seconds in background before auto-lock (0 = immediately) */
    var autoLockSec by IntPref("auto_lock", 30)
    var lockOnScreenOff by BoolPref("lock_screen_off", true)
    /** Failed unlocks before crypto-wipe (0 = never) */
    var wipeAfter by IntPref("wipe_after", 0)
    var failed by IntPref("failed", 0)
    var wiped by BoolPref("wiped", false)
    /** Call screening: 0 = off, 1 = unknown + hidden callers */
    var screenMode by IntPref("screen_mode", 0)
    var screenDelaySec by IntPref("screen_delay", 3)
    var greeting by StrPref("greeting", "")
    /** Fake call: what the "caller" says after you answer. 0 nothing, 1 typed text, 2 audio file. */
    var fakeVoice by IntPref("fake_voice", 0)
    var bioOffered by BoolPref("bio_offered", false)
    /** The step-by-step setup is still to be finished (set after the first PIN, or from Settings). */
    var setupPending by BoolPref("setup_pending", false)
    /** Offer a short note when a call ends (encrypted in the vault). Off unless turned on. */
    var callNotes by BoolPref("call_notes", false)
    /** "Remind me" on a missed call: minutes until the reminder (0 = off). */
    var remindMin by IntPref("remind_min", 0)
    /** Front-camera photo of whoever enters the fake or a wrong PIN (needs the camera permission). */
    var intruderPhoto by BoolPref("intruder_photo", false)
    /** Text record of calls: start it on every call by itself (off: only with the button). */
    var transcribeAuto by BoolPref("tx_auto", false)
    /** Language spoken in calls ("" = the app's language) and the one to translate into ("" = none). */
    var transcribeLang by StrPref("tx_lang", "")
    var transcribeTo by StrPref("tx_to", "")
    var fakeVoiceText by StrPref("fake_voice_text", "")
    var fakeVoiceFile by StrPref("fake_voice_file", "")
    var ttsVoice by StrPref("tts_voice", "")
    /** Live call translation: the caller's language (BCP-47, e.g. "en-US"). Yours is the app language. */
    var translateTheirs by StrPref("tr_theirs", "en-US")
    /** Allow the phone's standard speech service when a language has no on-device model (it may use the network). */
    var translateCloudAsr by BoolPref("tr_cloud_asr", false)
    /** User's own quick phrases, one per line (empty = built-in set). */
    var phrases by StrPref("phrases", "")
    var wordFilter by BoolPref("word_filter", true)
    /** Decoy (wrong passcode) shows fake contacts + history instead of an empty dialer. */
    var decoyFake by BoolPref("decoy_fake", true)
    var decoySeed by LongPref("decoy_seed", 0L)
    /** User-edited fake contacts, "Name | number" per line (empty = generated). */
    var decoyContacts by StrPref("decoy_contacts", "")
    /** Blocked word stems, one per line (empty = built-in list). */
    var blockedWords by StrPref("blocked_words", "")
    /** pitch / rate in percent (100 = normal) */
    var ttsPitch by IntPref("tts_pitch", 100)
    /** Where the assistant's voice plays during a call: 0 alarm, 1 call, 2 media, 3 assistant. */
    var audioRoute by IntPref("audio_route", 0)
    var ttsRate by IntPref("tts_rate", 100)
    /** 0 = system, 1 = English, 2 = Bulgarian */
    var language by IntPref("language", 0)
    var lastFakeName by StrPref("fake_name", "")
    var lastFakeNumber by StrPref("fake_number", "+359 88 000 0000")

    var vaultTags: Set<String>
        get() = p.getStringSet("vault_tags", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("vault_tags", v).apply()
    var blockTags: Set<String>
        get() = p.getStringSet("block_tags", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("block_tags", v).apply()

    fun clearAll() = p.edit().clear().commit()

    private inner class IntPref(val k: String, val d: Int) {
        operator fun getValue(t: Any?, pr: kotlin.reflect.KProperty<*>) = p.getInt(k, d)
        operator fun setValue(t: Any?, pr: kotlin.reflect.KProperty<*>, v: Int) { p.edit().putInt(k, v).commit() }
    }
    private inner class LongPref(val k: String, val d: Long) {
        operator fun getValue(t: Any?, pr: kotlin.reflect.KProperty<*>) = p.getLong(k, d)
        operator fun setValue(t: Any?, pr: kotlin.reflect.KProperty<*>, v: Long) { p.edit().putLong(k, v).commit() }
    }
    private inner class BoolPref(val k: String, val d: Boolean) {
        operator fun getValue(t: Any?, pr: kotlin.reflect.KProperty<*>) = p.getBoolean(k, d)
        operator fun setValue(t: Any?, pr: kotlin.reflect.KProperty<*>, v: Boolean) { p.edit().putBoolean(k, v).commit() }
    }
    private inner class StrPref(val k: String, val d: String) {
        operator fun getValue(t: Any?, pr: kotlin.reflect.KProperty<*>) = p.getString(k, d) ?: d
        operator fun setValue(t: Any?, pr: kotlin.reflect.KProperty<*>, v: String) { p.edit().putString(k, v).commit() }
    }
}
