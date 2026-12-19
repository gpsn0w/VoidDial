# VoidDial

Private, hardened dialer for Android 10+. No accounts, no cloud; the internet is used only to download the offline call translator once. English and Bulgarian UI.

## Install
Download `VoidDial-x.y.z.apk` from [Releases](https://github.com/gpsn0w/VoidDial/releases), install it, then set VoidDial as the default phone app (and as the caller ID & spam app for blocking).

## Features
- **Logo-only lock screen.** Nothing hints at a fingerprint or a passcode: touch the sensor to open the vault, or tap the logo to type a passcode.
- **Fake passcode.** An optional passcode you can hand over; it opens the decoy (any other wrong passcode does too).
- **Passcode on every open.** A wrong passcode silently opens a fully working **decoy** dialer with believable fake contacts and a call history that keeps moving with the date. Fake contacts can be edited or regenerated. Nothing is ever deleted — every attempt is logged in the vault.
- **Encrypted vault.** Recordings, private contacts, private call history and security events are sealed with an RSA-3072 public key (AES-256-GCM per item). They can be *written* while locked but only *read* after unlock.
- **Hardware binding.** The vault header is wrapped by a non-exportable Android Keystore key (StrongBox/TEE), so copied files cannot be brute-forced off the device.
- **Call recording.** Manual or auto (private contacts / all calls). Tries true two-way `VOICE_CALL`, falls back to the mic with optional speaker so both sides are captured (the only no-root option on stock Android).
- **Fake call.** Now or in 10 s – 5 min; wakes the screen and looks like a real VoidDial call. When you answer, the "caller" can stay silent, speak text you typed (one sentence per line, with pauses) or play an audio file — through the earpiece, or the speaker if you turn it on.
- **Ghost calls.** Moves calls out of the system call log into the encrypted vault (private contacts or all calls). Optional auto-purge of the system log.
- **Call blocking.** Hidden numbers, unknown callers, prefixes, encrypted blocklist. Blocked calls skip the system log.
- **Private contacts** kept outside the system address book. While locked, the app recognises them only through keyed HMAC tags and shows them as "Private contact".
- **Caller names** from the phone's address book on incoming calls, in recents and in the private history.
- **Fingerprint unlock (optional, fingerprint only — never face).** Listens on the sensor directly, no system sheet. Works with Class 3 sensors (key unlocked by the fingerprint itself) and falls back to a hardware-bound key behind the system prompt on phones with Class 2 sensors. Fingerprint prompt first; after 3 unrecognised reads or "Use passcode" it falls back to the passcode. The vault key is wrapped by a per-use biometric Keystore key that is invalidated when a new fingerprint is enrolled. A failed fingerprint never opens the decoy — to show the decoy under coercion, tap "Use passcode" and type any wrong passcode.
- **Voice assistant.** Auto-answers unknown and hidden callers, speaks a greeting with a synthetic voice and shows what the caller says (on-device recognition only). During any call you can type, or tap a quick phrase, and the phone speaks for you, so your own voice is never heard. Your own quick phrases, plus a rude-word filter with an editable list. Uses the phone's text-to-speech engine — for natural offline Piper voices install [SherpaTTS](https://f-droid.org/packages/org.woheller69.ttsengine/).
- **Intrusion log** of wrong-passcode attempts.
- **Hardening:** `FLAG_SECURE` (no screenshots or recents preview), tapjacking filter, hidden overlays, backups disabled, plaintext temp files shredded.

## Build
```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
./gradlew assembleRelease
```
Output: `app/build/outputs/apk/release/app-release.apk` (~2 MB). The release is currently signed with the debug key.

Debug builds allow screenshots so the UI can be reviewed. Release builds never do.

## Limits
- Two-way recording on stock Android 10+ needs a ROM or device that allows `VOICE_CALL`. Otherwise the mic + speaker fallback is used.
- Stock Android gives apps no way to inject audio into the call itself, so the assistant's voice goes out through the loudspeaker and microphone. How well the other side hears it depends on the phone's echo cancellation.
- Caller transcription needs on-device speech recognition with the language pack downloaded (Android 12+).
- After a wipe, the app stays in decoy mode. To start over, clear the app's data in Android Settings.

## License
GPL-3.0 — see [LICENSE](LICENSE).

(c) 2026 Gabriel Zhechev (gpsn0w). Made by gpsn0w & Claude.
