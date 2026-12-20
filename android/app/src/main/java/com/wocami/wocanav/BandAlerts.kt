package com.wocami.wocanav

import com.wocami.wocanav.protocol.NotificationProtocol
import java.time.ZonedDateTime

/** Main-thread only. Android keys include the user, tag and package. Reserve id 0 for calls. */
internal class BandAlerts(private val log: (String) -> Unit) {
    enum class Source { PHONE, ZALO, TEST }
    private data class Call(val source: Source, val key: String?)
    private data class Posted(val pkg: String, val id: Int)
    private data class Recent(val key: String, val text: String)
    private val posted = mutableMapOf<String, Posted>()
    private val visibleIds = mutableSetOf<Long>()
    private var previewUntil = 0L
    private val recent = mutableMapOf<Recent, Long>()
    private var call: Call? = null
    val ringing get() = call?.source
    var send: ((ByteArray, String) -> Boolean)? = null

    fun blocksMap(now: Long) = call != null || visibleIds.isNotEmpty() || now < previewUntil

    fun dismissed(ids: List<Long>) {
        visibleIds.removeAll(ids.toSet())
    }

    private fun emit(data: ByteArray, description: String): Boolean {
        if (data.size > 65533) {
            log("Bỏ qua $description vì gói tin quá dài")
            return false
        }
        if (send?.invoke(data, description) == true) return true
        log("Bỏ qua $description vì vòng chưa kết nối")
        return false
    }

    fun message(pkg: String, app: String, title: String, text: String, key: String?,
                time: ZonedDateTime, elapsed: Long, suppressed: Boolean) {
        val body = text.trim()
        if (body.isEmpty()) return
        if (suppressed) {
            log("Bỏ qua thông báo $pkg khi dẫn đường")
            return
        }
        recent.entries.removeAll { elapsed - it.value >= 5000 }
        if (key != null && Recent(key, body) in recent) return
        var id = posted[key]?.id ?: (key?.hashCode() ?: elapsed.toInt())
        while (id == 0 || posted.any { it.key != key && it.value.id == id }) id++
        val packet = NotificationProtocol.message(pkg, app, title.limit(), body.limit(), time, id, key)
        if (!emit(packet, "7/0 thông báo $pkg #${id.toUInt()}")) return
        if (key != null) {
            visibleIds += id.toUInt().toLong()
            posted[key] = Posted(pkg, id)
            recent[Recent(key, body)] = elapsed
        } else previewUntil = elapsed + 10000 // Keyless debug preview has no Android removal event.
    }

    fun removed(key: String) {
        end(Source.ZALO, key)
        val item = posted.remove(key) ?: return
        visibleIds.remove(item.id.toUInt().toLong())
        emit(NotificationProtocol.dismiss(item.pkg, item.id, key), "7/1 xóa ${item.pkg} #${item.id.toUInt()}")
    }

    fun reconcile(activeKeys: Set<String>) {
        posted.keys.minus(activeKeys).forEach(::removed)
        call?.key?.takeUnless { it in activeKeys }?.let(::removed)
    }

    fun incoming(source: Source, name: String, number: String, key: String? = null) {
        val next = Call(source, key)
        if (call == next) return
        if (call != null && source != Source.PHONE) {
            log("Bỏ qua cuộc gọi $source khi vòng đang báo cuộc gọi khác")
            return
        }
        val packet = NotificationProtocol.incoming(name.limit(), number.limit(), ZonedDateTime.now())
        if (emit(packet, "7/0 cuộc gọi đến $source")) call = next
    }

    fun end(source: Source, key: String? = null) {
        if (call != Call(source, key)) return
        call = null
        emit(NotificationProtocol.endCall(), "7/1 kết thúc cuộc gọi $source")
    }

    fun disconnected() {
        call = null
        visibleIds.clear()
        previewUntil = 0
    }

    private fun String.limit(): String = if (length <= 200) this
        else substring(0, offsetByCodePoints(0, minOf(200, codePointCount(0, length))))
}
