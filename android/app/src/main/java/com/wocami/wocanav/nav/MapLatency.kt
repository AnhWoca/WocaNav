package com.wocami.wocanav.nav

import org.json.JSONObject

/** All phone timestamps come from elapsedRealtime. Band ms is a duration, never a clock offset. */
internal class MapLatency {
    private data class Sent(val fixAt: Long, val renderMs: Long, val sendMs: Long)
    private val pending = linkedMapOf<Int, Sent>()
    private val samples = ArrayDeque<Long>()
    var median: Long? = null
        private set

    fun sent(id: Int, fixAt: Long, renderMs: Long, sendMs: Long) {
        pending[id] = Sent(fixAt, renderMs, sendMs)
        if (pending.size > 60) pending.remove(pending.keys.first())
    }

    fun receive(json: String, now: Long): String? {
        val ack = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (ack.optString("t") != "ack") return null
        val id = ack.optInt("id", -1)
        val bandMs = ack.optLong("ms", -1)
        if (bandMs < 0) return null
        val sent = pending.remove(id) ?: return null
        val total = now - sent.fixAt
        if (total < 0) return null
        samples.addLast(total)
        if (samples.size > 11) samples.removeFirst()
        val sorted = samples.sorted()
        median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
        return "Bản đồ id=$id trễ tổng=$total ms (vẽ ${sent.renderMs}, gửi ${sent.sendMs}, vòng $bandMs)"
    }
}
