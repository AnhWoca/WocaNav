package com.wocami.wocanav.protocol

import android.graphics.drawable.ColorDrawable
import com.wocami.wocanav.band.BandIcons
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BandIconsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val pkg = "com.zing.zalo"

    private suspend fun post(address: String, query: String = "com.zing.", format: Int = 2,
                             size: Int = 2, errno: Long = 0): ProtocolTest.Rig = coroutineScope {
        val rig = ProtocolTest.Rig()
        val icons = BandIcons(context, address, rig.session, rig.client) { rig.logs += it }
        val worker = launch(start = CoroutineStart.UNDISPATCHED) { icons.run() }
        try {
            rig.band.apply {
                expectedType = 50
                expectedFile = "563412ff".repeat(4).hexToBytes()
                chunkSize = 12
                resume = 3
                iconQuery = query
                iconRequest = "0807100f4a087a06080010%02x18%02x".format(format, size)
                this.errno = errno
            }
            rig.session.onCommand = { cmd ->
                if (!rig.client.handle(cmd)) NotificationProtocol.reply(cmd)?.let(icons::handle)
            }
            val bytes = NotificationProtocol.message(pkg, "Zalo", "An", "Chào", ZonedDateTime.now(), 1, "k")
            rig.session.sendCommand(bytes) { icons.sent(bytes) }
            // Run each leg (post, reply, upload, final ACK) on this test's event loop.
            repeat(8) { rig.run(); yield() }
            rig.session.sendCommand(NotificationProtocol.dismiss(pkg, 1, "k"))
            rig.run()
            assertEquals(7 to 1, rig.band.commands.last())
            rig
        } finally {
            worker.cancelAndJoin()
        }
    }

    @Test fun echoTruncatedQueryRenderResumeAndCachePerBand() = runBlocking {
        shadowOf(context.packageManager).setApplicationIcon(pkg, ColorDrawable(0xff123456.toInt()))
        val first = post("A")
        assertTrue(first.logs.joinToString("\n"), first.band.verified)
        assertEquals(5, first.band.parts)
        assertTrue(first.logs.any { "success=true" in it })
        assertEquals(listOf(7 to 0, 7 to 15, 22 to 0, 7 to 1), first.band.commands)
        assertEquals(listOf(7 to 0, 7 to 1), post("A", pkg).band.commands)
        assertTrue(post("B", pkg).band.verified)
    }

    @Test fun ignoreUnknownAppsBadRequestsAndRetryRejectedUploads() = runBlocking {
        shadowOf(context.packageManager).setApplicationIcon(pkg, ColorDrawable(0xff123456.toInt()))
        assertEquals(listOf(7 to 0, 7 to 1), post("A", "com.unrelated").band.commands)
        assertFalse(22 to 0 in post("A", format = 99).band.commands)
        assertFalse(22 to 0 in post("A", size = 0).band.commands)
        val rejected = post("A", errno = 9)
        assertEquals(0, rejected.band.parts)
        assertTrue(rejected.logs.any { "success=false" in it })
        assertTrue(post("A").band.verified)
    }
}
