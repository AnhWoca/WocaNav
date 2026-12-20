package com.wocami.wocanav.band

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.protocol.IconFormat
import com.wocami.wocanav.protocol.NotificationProtocol
import com.wocami.wocanav.protocol.NotificationProtocol.Reply
import com.wocami.wocanav.protocol.RpkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** One worker per socket. Requests contain no package, so only advertise one icon at a time. */
internal class BandIcons(
    private val context: Context,
    private val address: String,
    private val session: BandSession,
    private val client: RpkClient,
    private val log: (String) -> Unit,
) {
    private data class Query(val wire: String, val pkg: String)
    private val queries = Channel<Query>(32)
    private val notified = mutableSetOf<String>()
    @Volatile private var waiting: CompletableDeferred<Reply.IconRequest>? = null

    // Both callbacks run under the session lock. Never look up or render Drawables here.
    fun sent(bytes: ByteArray) {
        NotificationProtocol.postedPackage(bytes)?.let { notified.add(it) }
    }

    fun handle(reply: Reply) {
        when (reply) {
            is Reply.IconQuery -> {
                val wire = reply.pkg.orEmpty()
                val pkg = when {
                    wire.isBlank() -> null
                    wire in notified -> wire
                    else -> notified.singleOrNull { it.startsWith(wire) }
                }
                log("Icon query $wire → ${pkg ?: "bỏ qua, không khớp ứng dụng đã gửi"}")
                if (pkg != null && session.protocolVersion >= 2 && !queries.trySend(Query(wire, pkg)).isSuccess)
                    log("Icon $pkg: hàng chờ đầy")
            }
            is Reply.IconRequest -> {
                log("Icon request format=${reply.format} size=${reply.size} status=${reply.status}")
                if (waiting?.complete(reply) != true) log("Bỏ qua icon request không có query đang chờ")
            }
            else -> Unit
        }
    }

    suspend fun run() {
        for (query in queries) {
            try {
                serve(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Icon upload ${query.pkg} bỏ qua: ${e.message}")
            }
        }
    }

    private suspend fun serve(query: Query) {
        val pkg = query.pkg
        val cache = context.getSharedPreferences("band_notification_icons", Context.MODE_PRIVATE)
        val uploaded = cache.getStringSet(address, null).orEmpty()
        if (pkg in uploaded) {
            log("Icon $pkg đã tải lên vòng này")
            return
        }
        // An installation owns 22/0 until its result. Don't start the icon handshake in the meantime.
        while (client.installPending) delay(100)
        val drawable = context.packageManager.getApplicationIcon(pkg)
        val sent = CompletableDeferred<Unit>()
        val response = CompletableDeferred<Reply.IconRequest>()
        currentCoroutineContext().ensureActive()
        val request = try {
            session.sendCommand(NotificationProtocol.iconReply(query.wire), what = "7/15 icon reply $pkg") {
                waiting = response
                sent.complete(Unit)
            }
            sent.await()
            withTimeoutOrNull(15_000) { response.await() }
        } finally {
            waiting = null
        }
        if (request == null) {
            log("Icon $pkg: timeout 7/15")
            return
        }
        val format = IconFormat.from(request.format)
        val size = request.size
        if ((request.status ?: 0L) != 0L || format == null || size == null || size !in 1L..IconFormat.MAX_SIDE.toLong()) {
            log("Bỏ qua icon $pkg: status=${request.status} format=${request.format} size=$size")
            return
        }
        val side = size.toInt()
        val bitmap = drawable.toBitmap(side, side, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(side * side)
        bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
        val bytes = format.encode(pixels, side)
        val result = CompletableDeferred<Boolean>()
        while (client.installPending) delay(100)
        currentCoroutineContext().ensureActive()
        client.uploadIcon(pkg, bytes) { result.complete(it) }
        if (result.await()) cache.edit().putStringSet(address, uploaded + pkg).apply()
    }
}
