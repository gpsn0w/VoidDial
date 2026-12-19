# Google Play listing (draft)

**App name:** VoidDial — Private Dialer

**Short description (80):** Private phone app: encrypted vault, decoy passcode, fingerprint, offline.

**Full description:**
VoidDial is a phone app built for privacy. It works as your normal dialer (calls, contacts, recents, missed calls) and adds an encrypted private space that only you can open.

• Logo-only lock screen: touch the fingerprint sensor or tap the logo for your passcode
• Fingerprint only (never face)
• Fake passcode: opens a believable decoy phone with fake contacts and calls
• Private contacts and history, encrypted on your phone
• Call recording, auto-delete of the system call log
• Fake incoming call — the caller can speak your text or play an audio file
• Voice assistant that answers unknown numbers for you
• Block hidden and unknown callers
• No accounts, no ads, no tracking; internet only to download the offline translator once
• Open source (GPL-3.0)

**Category:** Communication · **Contact email:** (your support email) · **Privacy policy:** https://github.com/gpsn0w/VoidDial/blob/main/PRIVACY.md

## Permissions declaration (Play Console → App content)
- Call log & phone: **Default phone handler** (VoidDial asks to become the default dialer).
- Contacts (read / write): caller names, the built-in contacts app (add, edit, delete, favourites).
- Microphone: call recording (user-started) and the voice assistant.
- Full-screen intent: incoming calls (calling app — allowed).
- Foreground service type `phoneCall`: the in-call service while a call is on.
