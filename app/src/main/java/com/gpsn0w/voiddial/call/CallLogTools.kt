package com.gpsn0w.voiddial.call

import android.content.Context
import android.provider.CallLog
import com.gpsn0w.voiddial.core.Crypto
import com.gpsn0w.voiddial.core.LogKind
import com.gpsn0w.voiddial.core.PrivateLogEntry
import com.gpsn0w.voiddial.core.Vault

data class SystemCall(val id: Long, val number: String, val name: String?, val type: Int, val date: Long, val duration: Long)

object CallLogTools {
    fun kindOf(type: Int) = when (type) {
        CallLog.Calls.OUTGOING_TYPE -> LogKind.OUTGOING
        CallLog.Calls.MISSED_TYPE -> LogKind.MISSED
        CallLog.Calls.REJECTED_TYPE -> LogKind.REJECTED
        CallLog.Calls.BLOCKED_TYPE -> LogKind.BLOCKED
        else -> LogKind.INCOMING
    }

    fun read(ctx: Context, limit: Int = 300): List<SystemCall> = runCatching {
        val out = ArrayList<SystemCall>()
        ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
            null, null, CallLog.Calls.DATE + " DESC"
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                out += SystemCall(c.getLong(0), c.getString(1) ?: "", c.getString(2), c.getInt(3), c.getLong(4), c.getLong(5))
            }
        }
        out
    }.getOrDefault(emptyList())

    /** Moves every system-log entry for [number] since [since] into the encrypted private log. */
    fun ghost(ctx: Context, number: String, since: Long) {
        val n = Crypto.normalize(number)
        if (n.isEmpty()) return
        val vault = Vault(ctx)
        read(ctx, 50).filter { it.date >= since - 60_000 && Crypto.normalize(it.number) == n }.forEach {
            vault.appendLog(PrivateLogEntry(kindOf(it.type), it.number, it.date, it.duration))
            delete(ctx, it.id)
        }
    }

    fun delete(ctx: Context, id: Long) = runCatching {
        ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls._ID + "=?", arrayOf(id.toString()))
    }

    fun purgeOlderThan(ctx: Context, days: Int) {
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        runCatching { ctx.contentResolver.delete(CallLog.Calls.CONTENT_URI, CallLog.Calls.DATE + "<?", arrayOf(cutoff.toString())) }
    }
}
