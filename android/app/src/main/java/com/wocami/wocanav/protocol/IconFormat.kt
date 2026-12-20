package com.wocami.wocanav.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

// Wire identifiers in Gadgetbridge's XiaomiBitmapUtils. Input is Android getPixels() ARGB,
// top to bottom, with no padding. Both 8888 formats carry the original fourth byte.
internal enum class IconFormat(val id: Long, private val bytesPerPixel: Int) {
    RGB565_LE(0, 2), RGB565_BE(1, 2), XRGB8888_LE(2, 4), ARGB8888_LE(3, 4),
    ARGB8565_LE(7, 3), ABGR8565_LE(8, 3);

    fun encode(pixels: IntArray, side: Int): ByteArray {
        require(side in 1..MAX_SIDE && pixels.size == side * side)
        val output = ByteBuffer.allocate(pixels.size * bytesPerPixel)
            .order(if (this == RGB565_BE) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)
        for (argb in pixels) {
            if (bytesPerPixel == 4) {
                output.putInt(argb)
                continue
            }
            val r = (argb ushr 19) and 31
            val g = (argb ushr 10) and 63
            val b = (argb ushr 3) and 31
            val rgb = if (this == ABGR8565_LE) (b shl 11) or (g shl 5) or r
                      else (r shl 11) or (g shl 5) or b
            output.putShort(rgb.toShort())
            if (bytesPerPixel == 3) output.put((argb ushr 24).toByte())
        }
        return output.array()
    }

    companion object {
        const val MAX_SIDE = 512 // Bound allocations before converting an untrusted uint32 size.
        fun from(id: Long?) = entries.find { it.id == id }
    }
}
