package com.gpsn0w.voiddial.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

data class SysContact(val name: String, val number: String)

object Phone {
    fun has(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun call(ctx: Context, number: String) {
        if (number.isBlank()) return
        val uri = Uri.fromParts("tel", number, null)
        if (has(ctx, Manifest.permission.CALL_PHONE)) {
            runCatching { ctx.getSystemService(TelecomManager::class.java).placeCall(uri, null); return }
        }
        runCatching { ctx.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Long-press 1: the carrier's voicemail. */
    fun voicemail(ctx: Context) {
        val uri = Uri.fromParts("voicemail", "", null)
        runCatching { ctx.getSystemService(TelecomManager::class.java).placeCall(uri, null) }
            .onFailure { android.widget.Toast.makeText(ctx, com.gpsn0w.voiddial.core.tr("No voicemail number set by your carrier", "Операторът няма зададен номер за гласова поща"), android.widget.Toast.LENGTH_SHORT).show() }
    }

    fun isDefaultDialer(ctx: Context) = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_DIALER)
    fun isScreener(ctx: Context) = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    fun roleIntent(ctx: Context, role: String): Intent = ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(role)

    fun contacts(ctx: Context): List<SysContact> = runCatching {
        if (!has(ctx, Manifest.permission.READ_CONTACTS)) return emptyList()
        val out = LinkedHashMap<String, SysContact>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val num = c.getString(1) ?: continue
                out.putIfAbsent(name + "|" + num.filter { it.isDigit() }, SysContact(name, num))
            }
        }
        out.values.toList()
    }.getOrDefault(emptyList())

    /** Name from the phone's address book for [number], or null (also when contacts permission is missing). */
    fun contactName(ctx: Context, number: String): String? {
        if (number.isBlank() || !has(ctx, Manifest.permission.READ_CONTACTS)) return null
        return runCatching {
            ctx.contentResolver.query(
                android.net.Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    val runtimePerms: Array<String> get() = buildList {
        add(Manifest.permission.CALL_PHONE); add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CONTACTS); add(Manifest.permission.WRITE_CONTACTS); add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_CALL_LOG); add(Manifest.permission.WRITE_CALL_LOG)
        if (android.os.Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
}
