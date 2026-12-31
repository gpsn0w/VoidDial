package com.gpsn0w.voiddial.core

import org.json.JSONArray
import org.json.JSONObject

data class HiddenContact(val id: String, val name: String, val number: String) {
    fun json() = JSONObject().put("id", id).put("name", name).put("number", number)
    companion object { fun from(o: JSONObject) = HiddenContact(o.getString("id"), o.getString("name"), o.getString("number")) }
}

data class BlockedNumber(val number: String, val note: String = "") {
    fun json() = JSONObject().put("number", number).put("note", note)
    companion object { fun from(o: JSONObject) = BlockedNumber(o.getString("number"), o.optString("note")) }
}

enum class LogKind { INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, INTRUSION, WIPE_ARMED, SCREENED, NOTE }

data class PrivateLogEntry(val kind: LogKind, val number: String, val time: Long, val durationSec: Long = 0, val note: String = "") {
    fun json() = JSONObject().put("k", kind.name).put("n", number).put("t", time).put("d", durationSec).put("x", note)
    companion object {
        fun from(o: JSONObject) = PrivateLogEntry(
            runCatching { LogKind.valueOf(o.getString("k")) }.getOrDefault(LogKind.INCOMING),
            o.optString("n"), o.optLong("t"), o.optLong("d"), o.optString("x")
        )
    }
}

data class TranscriptInfo(val id: String, val number: String, val time: Long, val durationSec: Long, val spoken: String, val target: String,
                          val lines: List<com.gpsn0w.voiddial.assist.Transcriber.Line>)

data class RecordingInfo(val id: String, val number: String, val time: Long, val durationSec: Long, val bytes: Long) {
    fun json() = JSONObject().put("id", id).put("n", number).put("t", time).put("d", durationSec).put("b", bytes)
    companion object {
        fun from(o: JSONObject) = RecordingInfo(o.getString("id"), o.optString("n"), o.optLong("t"), o.optLong("d"), o.optLong("b"))
    }
}

fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }
