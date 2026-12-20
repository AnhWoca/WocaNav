package com.wocami.wocanav

import android.util.Base64

internal data class BandImage(val id: Int, val bytes: Int, val chunks: List<String>,
                              val fixAt: Long = 0, val renderMs: Long = 0) {
    companion object {
        fun encode(id: Int, jpeg: ByteArray, encode64: (ByteArray) -> String = {
            Base64.encodeToString(it, Base64.NO_WRAP)
        }): BandImage {
            // 6000 is divisible by four, so only the final chunk can contain padding.
            val parts = encode64(jpeg).chunked(6000)
            return BandImage(id, jpeg.size, parts.mapIndexed { i, part ->
                """{"t":"img","id":$id,"i":$i,"n":${parts.size},"d":"$part"}"""
            })
        }
    }
}

/** Main thread. Re-sample the latest nav state before every chunk, never build a backlog. */
internal class BandSendQueue {
    class Message(val json: String, val image: BandImage? = null, val chunkIndex: Int = -1)
    private var image: BandImage? = null
    private var index = 0
    var inFlight: Message? = null
        private set
    val busy get() = inFlight != null
    val hasImage get() = image != null || inFlight?.image != null

    fun replaceImage(next: BandImage?) {
        image = next
        index = 0
    }

    fun take(nav: String?): Message? {
        if (busy) return null
        val next = if (nav != null) Message(nav) else image?.let { Message(it.chunks[index], it, index) }
        inFlight = next
        return next
    }

    fun retry(message: Message) {
        if (inFlight === message) inFlight = null
    }

    // A slot stays occupied until V2 actually writes the message, even when its ACK window is full.
    fun written(json: String): BandImage? {
        val sent = inFlight ?: return null
        if (sent.json != json) return null
        inFlight = null
        val frame = sent.image ?: return null
        if (image !== frame || ++index < frame.chunks.size) return null
        replaceImage(null)
        return frame
    }

    fun clear() {
        inFlight = null
        replaceImage(null)
    }
}
