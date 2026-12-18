package com.gpsn0w.voiddial.core

import android.content.Context
import com.gpsn0w.voiddial.ui.SysContact
import kotlin.random.Random

/**
 * Fake content for the decoy (what a wrong passcode opens): plausible contacts and a call
 * history that always ends "today", so the phone looks normally used. Nothing real is shown
 * and nothing is ever deleted.
 */
object Decoy {
    private val bgNames = listOf(
        "Мама", "Тате", "Иван Георгиев", "Мария Петрова", "Гошо", "Ники", "Елена Димитрова", "Кирил",
        "Шефа", "Д-р Стоянова (зъболекар)", "Пицария", "Автосервиз", "Съседът Петър", "Бате Митко",
        "Деси", "Стефан Колев", "Баба", "Такси", "Офис", "Виктор"
    )
    private val enNames = listOf(
        "Mom", "Dad", "John Miller", "Sarah Brown", "Mike", "Nick", "Emma Wilson", "Chris",
        "Boss", "Dr. Stone (dentist)", "Pizza place", "Car service", "Neighbour Pete", "Uncle Tom",
        "Kate", "Steve Cole", "Grandma", "Taxi", "Office", "Victor"
    )

    fun enabled(ctx: Context) = Prefs(ctx).decoyFake

    private fun seed(ctx: Context): Long {
        val p = Prefs(ctx)
        if (p.decoySeed == 0L) p.decoySeed = Random.nextLong().let { if (it == 0L) 1L else it }
        return p.decoySeed
    }

    /** "Name | number" lines saved by the user, or a generated set. */
    fun contacts(ctx: Context): List<SysContact> {
        val custom = Prefs(ctx).decoyContacts.lines().mapNotNull { l ->
            val parts = l.split('|').map { it.trim() }
            if (parts.size >= 2 && parts[0].isNotEmpty() && parts[1].any { it.isDigit() }) SysContact(parts[0], parts[1]) else null
        }
        if (custom.isNotEmpty()) return custom.sortedBy { it.name.lowercase() }
        val r = Random(seed(ctx))
        val names = (if (Lang.bg) bgNames else enNames).shuffled(r).take(14)
        return names.map { SysContact(it, phone(r)) }.sortedBy { it.name.lowercase() }
    }

    private fun phone(r: Random): String {
        val op = listOf("87", "88", "89", "98").random(r)
        val d = (1..7).map { r.nextInt(10) }.joinToString("")
        return "+359 $op ${d.substring(0, 3)} ${d.substring(3)}"
    }

    data class Entry(val number: String, val name: String, val kind: LogKind, val time: Long, val durationSec: Long)

    /** Two weeks of calls, generated per day (stable across opens, moves forward with time). */
    fun recents(ctx: Context, now: Long = System.currentTimeMillis()): List<Entry> {
        val list = contacts(ctx)
        if (list.isEmpty()) return emptyList()
        // Family and close people get called more often.
        val weighted = list.flatMapIndexed { i, c -> List(if (i < 4) 3 else 1) { c } }
        val day = 86_400_000L
        val today = now / day
        val out = ArrayList<Entry>()
        for (d in 0 until 14) {
            val dayIdx = today - d
            val r = Random(seed(ctx) xor (dayIdx * 1_000_003L))
            repeat(r.nextInt(1, 5)) {
                val c = weighted.random(r)
                val hour = r.nextInt(8, 22); val min = r.nextInt(60)
                // local wall-clock time of that day (handles summer time and any time zone)
                val off = java.util.TimeZone.getDefault().getOffset(dayIdx * day)
                val t = dayIdx * day - off + hour * 3_600_000L + min * 60_000L
                if (t > now - 60_000) return@repeat
                val kind = when (r.nextInt(10)) { in 0..3 -> LogKind.OUTGOING; in 4..7 -> LogKind.INCOMING; else -> LogKind.MISSED }
                val dur = if (kind == LogKind.MISSED) 0L else r.nextLong(12, 600)
                out += Entry(c.number, c.name, kind, t, dur)
            }
        }
        return out.sortedByDescending { it.time }
    }

    /** New random set (used by "Generate new" in settings). */
    fun regenerate(ctx: Context) { Prefs(ctx).decoySeed = 0L; Prefs(ctx).decoyContacts = ""; seed(ctx) }
}
