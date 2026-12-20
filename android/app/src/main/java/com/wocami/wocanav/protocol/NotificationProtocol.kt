package com.wocami.wocanav.protocol

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Field references (Gadgetbridge, wire format only):
 * https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/GBProtobufGenerator/src/main/proto/xiaomi.proto
 * Command: type 1 = 7, subtype 2, notification 9, status 100.
 * https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/GBProtobufGenerator/src/main/proto/xiaomi/wear_notification.proto
 * Notification: 3 -> Notification2.1 -> Notification3, 4 -> dismiss.1[] -> NotificationId.
 * Notification3: package 1, appName 2, title 3, unknown 4, body 5, timestamp 6, uint32 id 7,
 * isCall 8, repliesAllowed 11, key 12, openOnPhone 13 (not offered).
 * NotificationId: id 1, package 2, key 4. Icons: reply 14, request 15 (status 1, format 2,
 * size 3), query 16 (package 1). No reply when the icon is unavailable.
 * https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/service/devices/xiaomi/services/XiaomiNotificationService.java
 * Subtypes: send 0, dismiss 1, reject 2, ignore 5, icon request 15, icon query 16.
 */
internal object NotificationProtocol {
    const val TYPE = 7
    private val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)

    private fun command(subtype: Int, field: Int, data: ProtoWriter) =
        XiaomiCommands.command(TYPE, subtype) { message(9, ProtoWriter().message(field, data)) }

    private fun post(pkg: String, app: String, title: String, body: String, time: ZonedDateTime,
                     id: Int, key: String?, call: Boolean): ByteArray {
        val content = ProtoWriter().string(1, pkg).string(2, app).string(3, title).string(4, "")
            .string(5, body).string(6, time.format(timestamp)).uint(7, id.toUInt().toLong())
        if (call) content.uint(8, 1).uint(11, 0)
        if (key != null) content.string(12, key)
        return command(0, 3, ProtoWriter().message(1, content))
    }

    fun message(pkg: String, app: String, title: String, body: String, time: ZonedDateTime, id: Int, key: String?) =
        post(pkg, app, title, body, time, id, key, false)

    fun incoming(name: String, number: String, time: ZonedDateTime) =
        post("phone", "phone", name, number.ifBlank { "?" }, time, 0, null, true)

    fun dismiss(pkg: String, id: Int, key: String?): ByteArray {
        val ref = ProtoWriter().uint(1, id.toUInt().toLong()).string(2, pkg)
        if (key != null) ref.string(4, key)
        return command(1, 4, ProtoWriter().message(1, ref))
    }

    fun endCall() = dismiss("phone", 0, null)

    // Field 14 is carried by subtype 15. Echo even a truncated name exactly as queried.
    fun iconReply(query: String) = command(15, 14, ProtoWriter().string(1, query))

    fun postedPackage(bytes: ByteArray): String? {
        val cmd = XiaomiCommands.parse(bytes) ?: return null
        if (cmd.type != TYPE || cmd.subtype != 0) return null
        val post = cmd.message.message(9)?.message(3)?.message(1) ?: return null
        return post.bytes(1)?.decodeToString()?.takeUnless { post.long(8) == 1L || it.isBlank() }
    }

    sealed interface Reply {
        data object Reject : Reply
        data object Mute : Reply
        data class Dismiss(val ids: List<Long>) : Reply
        data class IconQuery(val pkg: String?) : Reply
        data class IconRequest(val status: Long?, val format: Long?, val size: Long?) : Reply
        data object Other : Reply
    }

    fun reply(cmd: XiaomiCommands.Parsed): Reply? {
        if (cmd.type != TYPE) return null
        if ((cmd.status() ?: 0) != 0L) return Reply.Other
        return runCatching {
            val data = cmd.message.message(9)
            when (cmd.subtype) {
                1 -> Reply.Dismiss(data?.message(4)?.allBytes(1).orEmpty().mapNotNull { ProtoMessage.parse(it).long(1) })
                2 -> Reply.Reject
                5 -> Reply.Mute
                15 -> data?.message(15).let { Reply.IconRequest(it?.long(1), it?.long(2), it?.long(3)) }
                16 -> Reply.IconQuery(data?.message(16)?.bytes(1)?.decodeToString())
                else -> Reply.Other
            }
        }.getOrDefault(Reply.Other)
    }
}
