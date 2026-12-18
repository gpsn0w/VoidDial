package com.gpsn0w.voiddial.ui

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone as P
import android.provider.ContactsContract.CommonDataKinds.StructuredName as N
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts

/** A phone-book contact with all of its numbers. */
data class PhoneContact(
    val id: Long,
    val name: String,
    val numbers: List<PhoneNumber>,
    val starred: Boolean,
) {
    val first get() = numbers.firstOrNull()?.number.orEmpty()
}

data class PhoneNumber(val number: String, val type: Int = P.TYPE_MOBILE, val label: String? = null)

/** The phone's address book: read, add, edit, delete, favourite. Works with any account on the phone. */
object ContactsStore {
    fun canRead(ctx: Context) = Phone.has(ctx, Manifest.permission.READ_CONTACTS)
    fun canWrite(ctx: Context) = Phone.has(ctx, Manifest.permission.WRITE_CONTACTS)

    fun all(ctx: Context): List<PhoneContact> = runCatching {
        if (!canRead(ctx)) return emptyList()
        val map = LinkedHashMap<Long, PhoneContact>()
        ctx.contentResolver.query(
            P.CONTENT_URI,
            arrayOf(P.CONTACT_ID, P.DISPLAY_NAME_PRIMARY, P.NUMBER, P.TYPE, P.LABEL, P.STARRED),
            null, null, P.DISPLAY_NAME_PRIMARY + " COLLATE LOCALIZED ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                val num = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                val n = PhoneNumber(num, c.getInt(3), c.getString(4))
                val prev = map[id]
                map[id] = if (prev == null) PhoneContact(id, name, listOf(n), c.getInt(5) == 1)
                else if (prev.numbers.none { digits(it.number) == digits(num) }) prev.copy(numbers = prev.numbers + n) else prev
            }
        }
        map.values.toList()
    }.getOrDefault(emptyList())

    fun get(ctx: Context, id: Long) = all(ctx).firstOrNull { it.id == id }

    fun digits(s: String) = s.filter { it.isDigit() }.takeLast(9)

    /** Creates a contact on the phone (device-local) and returns its id. */
    fun add(ctx: Context, name: String, numbers: List<PhoneNumber>): Long? = runCatching {
        val ops = arrayListOf<ContentProviderOperation>(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build(),
            ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, N.CONTENT_ITEM_TYPE).withValue(N.DISPLAY_NAME, name).build(),
        )
        numbers.filter { it.number.isNotBlank() }.forEach { n ->
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, P.CONTENT_ITEM_TYPE).withValue(P.NUMBER, n.number).withValue(P.TYPE, n.type).build()
        }
        val res = ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        val raw = res[0].uri?.lastPathSegment?.toLongOrNull() ?: return null
        ctx.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID), RawContacts._ID + "=?", arrayOf(raw.toString()), null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else null }
    }.getOrNull()

    /** Renames the contact and replaces its numbers. */
    fun update(ctx: Context, id: Long, name: String, numbers: List<PhoneNumber>): Boolean = runCatching {
        val raw = rawIds(ctx, id).firstOrNull() ?: return false
        val ops = arrayListOf<ContentProviderOperation>()
        val hasName = ctx.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID),
            Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", arrayOf(raw.toString(), N.CONTENT_ITEM_TYPE), null)?.use { it.count > 0 } == true
        ops += if (hasName) ContentProviderOperation.newUpdate(Data.CONTENT_URI)
            .withSelection(Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", arrayOf(raw.toString(), N.CONTENT_ITEM_TYPE))
            .withValue(N.DISPLAY_NAME, name).withValue(N.GIVEN_NAME, null).withValue(N.FAMILY_NAME, null)
            .withValue(N.MIDDLE_NAME, null).withValue(N.PREFIX, null).withValue(N.SUFFIX, null).build()
        else ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw)
            .withValue(Data.MIMETYPE, N.CONTENT_ITEM_TYPE).withValue(N.DISPLAY_NAME, name).build()
        // numbers: drop the old ones on every raw contact of this person, write the new list once
        rawIds(ctx, id).forEach { r ->
            ops += ContentProviderOperation.newDelete(Data.CONTENT_URI)
                .withSelection(Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", arrayOf(r.toString(), P.CONTENT_ITEM_TYPE)).build()
        }
        numbers.filter { it.number.isNotBlank() }.forEach { n ->
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw)
                .withValue(Data.MIMETYPE, P.CONTENT_ITEM_TYPE).withValue(P.NUMBER, n.number).withValue(P.TYPE, n.type).build()
        }
        ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops); true
    }.getOrDefault(false)

    fun delete(ctx: Context, id: Long): Boolean = runCatching {
        ctx.contentResolver.delete(RawContacts.CONTENT_URI, RawContacts.CONTACT_ID + "=?", arrayOf(id.toString())) > 0
    }.getOrDefault(false)

    fun setStarred(ctx: Context, id: Long, on: Boolean): Boolean = runCatching {
        val v = android.content.ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (on) 1 else 0) }
        ctx.contentResolver.update(ContactsContract.Contacts.CONTENT_URI, v, ContactsContract.Contacts._ID + "=?", arrayOf(id.toString())) > 0
    }.getOrDefault(false)

    private fun rawIds(ctx: Context, id: Long): List<Long> =
        ctx.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), RawContacts.CONTACT_ID + "=?", arrayOf(id.toString()), null)
            ?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } } ?: emptyList()

    fun typeLabel(n: PhoneNumber): String = when (n.type) {
        P.TYPE_MOBILE -> com.gpsn0w.voiddial.core.tr("Mobile", "Мобилен")
        P.TYPE_HOME -> com.gpsn0w.voiddial.core.tr("Home", "Домашен")
        P.TYPE_WORK, P.TYPE_WORK_MOBILE -> com.gpsn0w.voiddial.core.tr("Work", "Служебен")
        P.TYPE_CUSTOM -> n.label ?: com.gpsn0w.voiddial.core.tr("Other", "Друг")
        else -> com.gpsn0w.voiddial.core.tr("Other", "Друг")
    }

    // ------------------------------------------------------------------ T9
    private val t9 = mapOf(
        '2' to "abcабвг", '3' to "defдежз", '4' to "ghiийкл", '5' to "jklмно",
        '6' to "mnoпрс", '7' to "pqrsтуф", '8' to "tuvхцч", '9' to "wxyzшщъьюя", '0' to " "
    )
    private fun keyOf(ch: Char): Char? = ch.lowercaseChar().let { c -> if (c.isDigit()) c else t9.entries.firstOrNull { c in it.value }?.key }

    /** Name as keypad digits, e.g. "Мама" → "5252". Each word separately so "6" finds "Иван Петров" by surname too. */
    private fun t9Words(name: String) = name.split(' ', '-', '.').filter { it.isNotBlank() }.map { w -> w.mapNotNull { keyOf(it) }.joinToString("") }

    /** Contacts matching what's been typed on the keypad: by number or by name (T9, Latin + Cyrillic). */
    fun search(list: List<PhoneContact>, typed: String): List<Pair<PhoneContact, String>> {
        val q = typed.filter { it.isDigit() }
        if (q.isEmpty()) return emptyList()
        return list.mapNotNull { c ->
            val byNum = c.numbers.firstOrNull { it.number.filter(Char::isDigit).contains(q) }
            when {
                byNum != null -> c to byNum.number
                t9Words(c.name).any { it.startsWith(q) } || t9Words(c.name).joinToString("").startsWith(q) -> c to c.first
                else -> null
            }
        }.take(20)
    }
}
