package com.gpsn0w.voiddial.call

import android.net.Uri
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import com.gpsn0w.voiddial.core.LogKind
import com.gpsn0w.voiddial.core.PrivateLogEntry
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault

/** Silently rejects hidden / unknown / blocklisted / prefix-matched callers. Fully offline. */
class VoidScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
        if (!incoming) { respondToCall(details, CallResponse.Builder().build()); return }

        val p = Prefs(this)
        val vault = Vault(this)
        val number = details.handle?.schemeSpecificPart ?: ""
        val presentation = details.handlePresentation
        val hidden = number.isBlank() || presentation == TelecomManager.PRESENTATION_RESTRICTED ||
            presentation == TelecomManager.PRESENTATION_UNKNOWN

        val reason: String? = when {
            vault.isVaultNumber(number) -> null
            hidden && p.blockHidden -> "hidden number"
            vault.isBlockedNumber(number) -> "blocklist"
            matchesPrefix(number, p.blockPrefixes) -> "prefix"
            p.blockUnknown && !inContacts(number) -> "unknown caller"
            else -> null
        }

        val r = if (reason != null) {
            vault.appendLog(PrivateLogEntry(LogKind.BLOCKED, number, System.currentTimeMillis(), note = reason))
            CallResponse.Builder()
                .setDisallowCall(true).setRejectCall(true)
                .setSkipCallLog(true).setSkipNotification(true)
                .build()
        } else CallResponse.Builder().build()
        respondToCall(details, r)
    }

    private fun matchesPrefix(number: String, prefixes: String): Boolean {
        if (number.isBlank()) return false
        val clean = number.filter { it.isDigit() || it == '+' }
        return prefixes.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.any { clean.startsWith(it) }
    }

    private fun inContacts(number: String): Boolean {
        if (number.isBlank()) return false
        return runCatching {
            contentResolver.query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup._ID), null, null, null
            )?.use { it.count > 0 } ?: false
        }.getOrDefault(true) // no permission -> never block by "unknown"
    }
}
