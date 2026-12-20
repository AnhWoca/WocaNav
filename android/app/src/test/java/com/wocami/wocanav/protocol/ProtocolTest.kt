package com.wocami.wocanav.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class ProtocolTest {

    // ---- CRC ----

    @Test
    fun crc16ArcCheckValue() {
        assertEquals(0xBB3D, SppPacketV2.crc16Arc("123456789".toByteArray()))
    }

    /** Same bit-by-bit algorithm Gadgetbridge uses; must agree with the table-free ARC version. */
    private fun gadgetbridgeStyleCrc(payload: ByteArray): Int {
        var crc = 0
        for (b in payload) for (j in 0 until 8) {
            crc = crc shl 1
            if (((crc shr 16) and 1) xor ((b.toInt() shr j) and 1) == 1) crc = crc xor 0x8005
        }
        return Integer.reverse(crc) ushr 16
    }

    @Test
    fun crcMatchesGadgetbridgeAlgorithm() {
        val r = Random(7)
        repeat(200) {
            val data = r.nextBytes(r.nextInt(0, 300))
            assertEquals(gadgetbridgeStyleCrc(data), SppPacketV2.crc16Arc(data))
        }
    }

    // ---- frames ----

    @Test
    fun versionRequestBytes() {
        assertEquals("badcfe00c003000000" + "00ef", SppPacketV1.versionRequest().encode().toHex())
    }

    @Test
    fun sessionStartFrame() {
        val f = SppPacketV2.sessionStart().encode()
        assertEquals("a5a502001600" + "1d4d", f.copyOf(8).toHex())
        assertEquals(30, f.size)
    }

    @Test
    fun v2RoundTripAndCorruption() {
        val p = SppPacketV2.data(42, SppPacketV2.CHANNEL_PROTOBUF, SppPacketV2.OPCODE_PLAINTEXT, byteArrayOf(1, 2, 3))
        val bytes = p.encode()
        assertEquals(p, SppPacketV2.decode(bytes))
        bytes[bytes.size - 1] = 9
        assertNull(SppPacketV2.decode(bytes))
    }

    @Test
    fun v1RoundTrip() {
        val p = SppPacketV1(2, true, false, 2, 5, 2, byteArrayOf(9, 8, 7))
        assertEquals(p, SppPacketV1.decode(p.encode()))
    }

    // ---- crypto ----

    @Test
    fun ccmNistExample1() {
        val c = AesCcm.encrypt(
            "404142434445464748494a4b4c4d4e4f".hexToBytes(), "10111213141516".hexToBytes(),
            "20212223".hexToBytes(), tagLen = 4, aad = "0001020304050607".hexToBytes()
        )
        assertEquals("7162015b4dac255d", c.toHex())
    }

    @Test
    fun ccmNistExample2() {
        val key = "404142434445464748494a4b4c4d4e4f".hexToBytes()
        val nonce = "1011121314151617".hexToBytes()
        val aad = "000102030405060708090a0b0c0d0e0f".hexToBytes()
        val c = AesCcm.encrypt(key, nonce, "202122232425262728292a2b2c2d2e2f".hexToBytes(), tagLen = 6, aad = aad)
        assertEquals("d2a1f0e051ea5f62081a7792073d593d1fc64fbfaccd", c.toHex())
        assertArrayEquals("202122232425262728292a2b2c2d2e2f".hexToBytes(), AesCcm.decrypt(key, nonce, c, 6, aad))
        c[0] = (c[0].toInt() xor 1).toByte()
        assertNull(AesCcm.decrypt(key, nonce, c, 6, aad))
    }

    @Test
    fun ccm12ByteNonceRoundTrip() {
        val key = ByteArray(16) { it.toByte() }
        val nonce = XiaomiCrypto.ccmNonce(byteArrayOf(1, 2, 3, 4), 7)
        assertEquals("010203040000000007000000", nonce.toHex())
        val plain = Random(1).nextBytes(77)
        assertArrayEquals(plain, AesCcm.decrypt(key, nonce, AesCcm.encrypt(key, nonce, plain)))
    }

    /** Expected values computed independently with Python's hmac module. */
    @Test
    fun keyDerivationVector() {
        val secret = ByteArray(16) { it.toByte() }
        val pn = ByteArray(16) { (0x10 + it).toByte() }
        val wn = ByteArray(16) { (0x20 + it).toByte() }
        assertEquals(
            "d738074e6570abb50d001db70f497a37923e295e02aecb7619a8e1b9f574c988" +
                "8676d22523869a15ee4340ac1bab5e35044aed283e7cace9aad41acb59fe75eb",
            XiaomiCrypto.deriveKeyMaterial(secret, pn, wn).toHex()
        )
        val k = XiaomiCrypto.deriveSessionKeys(secret, pn, wn)
        assertEquals(
            "17aa8eecac21d9d71cba6ea653d126d77abc2f4d0357f1cce01d433d40e42235",
            XiaomiCrypto.hmacSha256(k.decryptionKey, wn, pn).toHex()
        )
        assertEquals(
            "7e6e4d786282c1af4441b2ed315da93c8ae2c820a72df584d62315d73913a9dc",
            XiaomiCrypto.hmacSha256(k.encryptionKey, pn, wn).toHex()
        )
    }

    @Test
    fun ctrIsSymmetric() {
        val key = ByteArray(16) { (it * 3).toByte() }
        val data = Random(3).nextBytes(100)
        assertArrayEquals(data, XiaomiCrypto.ctr(key, XiaomiCrypto.ctr(key, data)))
    }

    // ---- protobuf ----

    @Test
    fun clockCommandForHoChiMinhCity() {
        val now = ZonedDateTime.of(2026, 12, 20, 17, 50, 12, 0, ZoneId.of("Asia/Ho_Chi_Minh"))
        val command = ProtoMessage.parse(XiaomiCommands.clockCommand(now, is24Hour = true))
        assertEquals(2L, command.long(1))
        assertEquals(3L, command.long(2))
        val clock = command.message(4)!!.message(4)!!
        val date = clock.message(1)!!
        assertEquals(2026L, date.long(1))
        assertEquals(12L, date.long(2))
        assertEquals(20L, date.long(3))
        val time = clock.message(2)!!
        assertEquals(17L, time.long(1))
        assertEquals(50L, time.long(2))
        assertEquals(12L, time.long(3))
        assertEquals(0L, time.long(4))
        val zone = clock.message(3)!!
        assertEquals(56L, zone.long(1)) // ProtoMessage reads the raw ZigZag varint for +28 quarters.
        assertEquals(0L, zone.long(2))
        assertEquals("Asia/Ho_Chi_Minh", zone.bytes(3)!!.decodeToString())
        assertEquals(0L, clock.long(4))
    }

    @Test
    fun clockSeparatesStandardOffsetAndDstOnEncryptedChannel() {
        val now = ZonedDateTime.of(2026, 7, 1, 17, 50, 12, 345_000_000, ZoneId.of("America/New_York"))
        val rig = Rig()
        rig.session.sendCommand(XiaomiCommands.clockCommand(now, is24Hour = false))
        rig.run()
        assertEquals(listOf(2 to 3), rig.band.commands)
        val clock = rig.band.lastCommand!!.message.message(4)!!.message(4)!!
        assertEquals(17L, clock.message(2)!!.long(1))
        assertEquals(345L, clock.message(2)!!.long(4))
        val zone = clock.message(3)!!
        assertEquals(39L, zone.long(1)) // -20 quarters, ZigZag encoded
        assertEquals(8L, zone.long(2))  // +4 quarters, ZigZag encoded
        assertEquals(1L, clock.long(4))
    }

    @Test
    fun nonceCommandEncoding() {
        val nonce = ByteArray(16) { 0x11 }
        // 08 01 | 10 1a | 1a 15 { f2 01 12 { 0a 10 <16 bytes> } }
        assertEquals(
            "0801101a1a15f201120a10" + "11".repeat(16),
            XiaomiCommands.nonceCommand(nonce).toHex()
        )
    }

    @Test
    fun companionDeviceKeepsExplicitZero() {
        val b = XiaomiCommands.companionDevice(35, "X", "VI")
        assertEquals("0800", b.copyOf(2).toHex())
        val m = ProtoMessage.parse(b)
        assertEquals(224L, m.long(4))
        assertEquals(35f, java.lang.Float.intBitsToFloat(m.long(2)!!.toInt()))
    }

    // ---- full handshake against a simulated V2 band ----

    @Test
    fun handshakeWithSimulatedBand() {
        val secret = ByteArray(16) { (0xA0 + it).toByte() }
        val band = FakeBand(secret)
        val logs = ArrayList<String>()
        val pump = Pump()
        val session = BandSession(secret, "POCO", 35, "VI", write = { pump.toBand += it }, log = { logs += it })
        session.start()
        pump.run(band, session)
        assertEquals(logs.joinToString("\n"), BandSession.State.Authenticated, session.state)
        assertEquals(2, session.protocolVersion)
        assertNotNull(band.receivedDeviceInfo)

        // After auth, an encrypted command must reach the band decryptable.
        session.sendCommand(XiaomiCommands.command(20, 0), what = "rpk list")
        pump.run(band, session)
        assertEquals(20, band.lastCommand?.type)
    }

    @Test
    fun handshakeRejectsWrongKey() {
        val band = FakeBand(ByteArray(16) { 1 })
        val pump = Pump()
        val session = BandSession(ByteArray(16) { 2 }, "POCO", 35, "VI", write = { pump.toBand += it }, log = {})
        session.start()
        pump.run(band, session)
        assertEquals(BandSession.State.Failed, session.state)
    }

    @Test
    fun rpkPayloadAndChunkLayout() {
        val md5 = "900150983cd24fb0d6963f7d28e17f72".hexToBytes()
        val bytes = RpkProtocol.payload("abc".toByteArray(), md5, 0)
        assertEquals("0040900150983cd24fb0d6963f7d28e17f72030000006162637fb41d1c", bytes.toHex())
        val parts = RpkProtocol.chunks(bytes, 16) {}.toList()
        assertEquals(listOf("030001000040900150983cd24fb0d696", "030002003f7d28e17f72030000006162",
            "03000300637fb41d1c"), parts.map { it.toHex() })
    }

    private fun sampleRpk(): RpkFile {
        val file = File.createTempFile("wocanav-", ".rpk", File("build"))
        try {
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry("manifest.json"))
                it.write("""{"package":"test.nav","versionCode":123,"name":"Đi đường"}""".toByteArray())
                it.putNextEntry(ZipEntry("assets/data"))
                it.write(Random(75).nextBytes(9200))
            }
            return RpkFile.read(file).also { assertArrayEquals(file.readBytes(), it.data) }
        } finally {
            file.delete()
        }
    }

    @Test
    fun nativeMessagesAndCallsShareTheAuthenticatedSessionWithoutLaunchingRpk() {
        val rig = Rig()
        val replies = mutableListOf<NotificationProtocol.Reply>()
        rig.session.onCommand = { cmd ->
            if (!rig.client.handle(cmd)) NotificationProtocol.reply(cmd)?.let { replies.add(it) }
        }
        val time = ZonedDateTime.parse("2026-12-20T09:08:07+07:00")
        rig.session.sendCommand(NotificationProtocol.message("pkg", "App", "An", "Chào", time, 1, "k"))
        rig.session.sendCommand(NotificationProtocol.dismiss("pkg", 1, "k"))
        rig.session.sendCommand(NotificationProtocol.incoming("An", "123", time))
        rig.session.sendCommand(NotificationProtocol.endCall())
        rig.run()
        assertEquals(listOf(7 to 0, 7 to 1, 7 to 0, 7 to 1), rig.band.commands)
        assertEquals(listOf(NotificationProtocol.Reply.Mute, NotificationProtocol.Reply.Reject), replies)
        rig.client.listApps()
        rig.run()
        assertEquals("test.nav", rig.apps.single().id)
    }

    internal class Rig {
        val secret = ByteArray(16) { it.toByte() }
        val pump = Pump()
        val band = FakeBand(secret, version = 3)
        val logs = mutableListOf<String>()
        val session = BandSession(secret, "POCO", 35, "VI", { pump.toBand += it }, { logs += it })
        val timers = mutableListOf<Pair<Long, () -> Unit>>()
        var apps = emptyList<BandApp>()
        val client = RpkClient(session, { logs += it }, { delay, task -> timers += delay to task }, { apps = it })

        init {
            session.onCommand = { client.handle(it) }
            session.start()
            run()
            assertEquals(BandSession.State.Authenticated, session.state)
            assertEquals(3, session.protocolVersion)
        }

        fun run() = pump.run(band, session)
    }

    @Test
    fun lastChunkMustBeAcknowledgedEvenAfterRetransmission() {
        val writes = mutableListOf<ByteArray>()
        val sender = V2Sender({ writes += it }, {})
        var acknowledged = 0
        sender.enqueue(2, 1, sequenceOf(byteArrayOf(1), byteArrayOf(2)), onAck = { acknowledged++ })
        assertEquals(0, acknowledged)
        sender.acknowledge(1, nack = true)
        assertEquals(3, writes.size)
        assertArrayEquals(writes[1], writes[2])
        assertEquals(0, acknowledged)
        sender.acknowledge(1, nack = false)
        sender.acknowledge(1, nack = false)
        assertEquals(1, acknowledged)
    }

    @Test
    fun iconTimeoutReleasesTheUploadSlotWithoutInstallProgress() {
        val rig = Rig()
        val results = mutableListOf<Boolean>()
        val file = sampleRpk()
        val progress = mutableListOf<RpkClient.InstallProgress>()
        rig.client.onInstall = { progress += it }
        rig.client.uploadIcon("pkg", ByteArray(16)) { results += it }
        assertTrue(runCatching { rig.client.installRpk(file) }.exceptionOrNull() is IllegalStateException)
        rig.timers.last().second()
        assertEquals(listOf(false), results)
        assertTrue(progress.isEmpty())
        rig.client.installRpk(file)
        assertTrue(progress.single().active)
        assertTrue(runCatching { rig.client.uploadIcon("pkg", ByteArray(16)) {} }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun installRpkAndRefreshList() {
        for (resume in listOf(0, 117)) {
            val rig = Rig()
            val file = sampleRpk()
            rig.band.expectedFile = file.data
            rig.band.resume = resume
            val progress = mutableListOf<RpkClient.InstallProgress>()
            rig.client.onInstall = { progress += it }
            if (resume != 0) rig.band.chunkSize = 33 // More than 256 frames, including sequence wrap.
            rig.client.installRpk(file)
            rig.run()
            assertTrue(rig.band.verified)
            assertEquals(listOf(20 to 1, 22 to 0, 20 to 0), rig.band.commands)
            assertTrue(rig.logs.any { it.endsWith("100%") })
            assertEquals(0, progress.first().percent)
            assertTrue(progress.any { it.percent == 100 && it.active })
            assertFalse(progress.last().active)
            assertEquals("test.nav", rig.apps.single().id)
            assertEquals("Đi đường", rig.apps.single().name)
            assertEquals(123L, rig.apps.single().versionCode)
        }
    }

    @Test
    fun installBlocksImagesAndNavUntilResultEvenAt100PercentAndResumesAfterFailure() {
        val file = sampleRpk()
        for (outcome in listOf("success", "rejected", "timeout")) {
            val rig = Rig()
            rig.band.expectedFile = file.data
            rig.band.respondToLaunch = true
            if (outcome == "rejected") rig.band.installCode = 3
            fun send(type: String) = rig.client.sendMessage("test.nav", """{"t":"$type"}""".encodeToByteArray())
            send("img")
            rig.run()
            rig.band.commands.clear()
            val progress = mutableListOf<RpkClient.InstallProgress>()
            rig.client.onInstall = { state ->
                progress += state
                if (state.active) for (type in listOf("img", "nav")) {
                    assertTrue(runCatching { send(type) }.exceptionOrNull() is IllegalStateException)
                }
            }
            rig.client.installRpk(file)
            if (outcome == "timeout") {
                rig.band.ignoreInstall = true
                rig.run()
                rig.timers.last().second()
            } else rig.run()
            assertTrue(progress.first().active)
            assertFalse(progress.last().active)
            assertEquals(outcome == "success", progress.any { it.active && it.percent == 100 })
            assertFalse(20 to 8 in rig.band.commands)
            send("nav")
            rig.run()
            send("img")
            rig.run()
            assertEquals(2, rig.band.commands.count { it == 20 to 8 })
        }
    }

    @Test
    fun rejectedInstallAndUploadAbortAndAllowRetry() {
        val rig = Rig()
        val file = sampleRpk()
        rig.band.expectedFile = file.data
        rig.band.installCode = 3
        var progress: RpkClient.InstallProgress? = null
        rig.client.onInstall = { progress = it }
        rig.client.installRpk(file)
        rig.run()
        assertEquals(false, progress?.active)
        assertEquals(listOf(20 to 1), rig.band.commands)
        rig.band.installCode = 0
        rig.band.errno = 9
        rig.client.installRpk(file)
        rig.run()
        assertEquals(0, rig.band.parts)
        assertEquals(false, progress?.active)
        assertTrue(rig.logs.any { "errno=9" in it })
        rig.band.errno = 0
        rig.client.installRpk(file)
        rig.run()
        assertTrue(rig.band.verified)
    }

    @Test
    fun launchFallbackAndNormalLaunchDeliverOnce() {
        for (respond in listOf(false, true)) {
            val rig = Rig()
            val json = """{"street":"Lê Thánh Tôn"}""".encodeToByteArray()
            rig.band.respondToLaunch = respond
            rig.client.sendMessage("test.nav", json)
            rig.run()
            val timer = rig.timers.single()
            assertEquals(4000L, timer.first)
            if (respond) assertArrayEquals(json, rig.band.message) else assertNull(rig.band.message)
            timer.second()
            rig.run()
            rig.session.onBytes(rig.band.launched())
            rig.run()
            assertArrayEquals(json, rig.band.message)
            assertEquals(listOf(20 to 0, 20 to 4, 20 to 8), rig.band.commands)
            // Once open, later updates go straight out without LAUNCH or a 4 s wait.
            val next = """{"street":"Hàng Lọng"}""".encodeToByteArray()
            rig.client.sendMessage("test.nav", next)
            rig.run()
            assertArrayEquals(next, rig.band.message)
            assertEquals(1, rig.timers.size)
            rig.client.endSession("test.nav")
            rig.run()
            assertEquals(listOf(20 to 0, 20 to 4, 20 to 8, 20 to 8, 20 to 7), rig.band.commands)
        }
    }

    @Test
    fun interconnectSyncsOnLookupAndOnIndependentStatusRequests() {
        val rig = Rig()
        rig.client.companionId = "test.nav"
        rig.client.listApps()
        rig.run()
        rig.session.onBytes(rig.band.launched())
        rig.run()
        rig.client.endSession("test.nav")
        rig.run()
        assertEquals(listOf(1L, 1L, 2L), rig.band.phoneStatuses)
        assertEquals(listOf(20 to 0, 20 to 7, 20 to 7, 20 to 7), rig.band.commands)
    }

    @Test
    fun deleteResolvesShaAndIncomingMessageIsExposed() {
        val rig = Rig()
        rig.client.deleteApp("test.nav")
        rig.run()
        assertEquals(listOf(20 to 0, 20 to 3, 20 to 0), rig.band.commands)
        var received: ByteArray? = null
        rig.client.onMessage = { app, bytes ->
            assertEquals("test.nav", app.id)
            received = bytes
        }
        val data = byteArrayOf(0, -1, 42)
        rig.session.onBytes(rig.band.event(9, 9, ProtoWriter().message(1, rig.band.ref()).bytes(2, data)))
        assertArrayEquals(data, received)
    }

    @Test
    fun cumulativeWindowNackAndWrap() {
        val frames = mutableListOf<ByteArray>()
        val sender = V2Sender({ frames += it }, {})
        sender.enqueue(2, 1, (0..300).asSequence().map { byteArrayOf(it.toByte()) })
        assertEquals(32, frames.size)
        sender.acknowledge(250, false) // stale
        assertEquals(32, frames.size)
        repeat(7) { sender.acknowledge(it * 32 + 31, false) }
        assertEquals(256, frames.size)
        sender.acknowledge(239, false)
        val before = frames.toList()
        sender.acknowledge(254, true)
        for (i in 254..271) assertArrayEquals(before[i], frames[272 + i - 254])
        assertEquals(29, SppPacketV2.decode(frames.last())!!.sequence)
        sender.reset()
        frames.clear()
        sender.configure("0201030000030002020000800302000300040200803e".hexToBytes())
        sender.enqueue(2, 1, sequenceOf(ByteArray(2), ByteArray(2), ByteArray(2), ByteArray(2)))
        assertEquals(3, frames.size)
        sender.acknowledge(0, false)
        assertEquals(4, frames.size)
    }

    /** Delivers frames one at a time, like a real socket, so neither side is re-entered. */
    internal class Pump {
        val toBand = ArrayDeque<ByteArray>()
        private val toPhone = ArrayDeque<ByteArray>()

        fun run(band: FakeBand, session: BandSession) {
            while (toBand.isNotEmpty() || toPhone.isNotEmpty()) {
                toBand.removeFirstOrNull()?.let { band.receive(it) { reply -> toPhone += reply } }
                toPhone.removeFirstOrNull()?.let { session.onBytes(it) }
            }
        }
    }

    /** V2 transport with either the original fixture or the Band 10 version/config from README. */
    internal class FakeBand(private val secret: ByteArray, private val version: Int = 2) {
        private val watchNonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
        private var phoneNonce = ByteArray(0)
        private var keys: SessionKeys? = null
        private var seq = 0
        var receivedDeviceInfo: ByteArray? = null
        var lastCommand: XiaomiCommands.Parsed? = null
        val commands = mutableListOf<Pair<Int, Int>>()
        var expectedFile = ByteArray(0)
        var expectedType = 64
        var iconQuery: String? = null
        var iconRequest = "0807100f4a087a06080010021802"
        var resume = 0
        var chunkSize: Int? = null
        var installCode = 0L
        var ignoreInstall = false
        var errno = 0L
        var verified = false
        var parts = 0
        private var expectedSeq = 0
        private val stream = ByteArrayOutputStream()
        var respondToLaunch = false
        var message: ByteArray? = null
        private val sha = ByteArray(32) { (it + 17).toByte() }
        private val md5 get() = MessageDigest.getInstance("MD5").digest(expectedFile)

        val phoneStatuses = mutableListOf<Long>()
        fun ref() = ProtoWriter().string(1, "test.nav").bytes(2, sha)
        fun launched() = event(6, 5, ref())
        fun event(subtype: Int, field: Int, value: ProtoWriter) = encrypted(XiaomiCommands.command(20, subtype) {
            message(22, ProtoWriter().message(field, value))
        })

        private fun encrypted(bytes: ByteArray) =
            SppPacketV2.data(seq++, 1, 2, XiaomiCrypto.ctr(keys!!.decryptionKey, bytes)).encode()

        private fun checkRef(info: ProtoMessage) {
            assertEquals("test.nav", info.bytes(1)!!.decodeToString())
            assertArrayEquals(sha, info.bytes(2))
        }

        private fun appCommand(cmd: XiaomiCommands.Parsed, reply: (ByteArray) -> Unit) {
            commands += cmd.type to cmd.subtype
            val rpk = cmd.message.message(22)
            when (cmd.type to cmd.subtype) {
                2 to 3 -> Unit // Set clock
                7 to 0 -> {
                    val content = cmd.message.message(9)!!.message(3)!!.message(1)!!
                    if (content.long(8) == 1L) {
                        reply(encrypted(XiaomiCommands.command(7, 5)))
                        reply(encrypted(XiaomiCommands.command(7, 2)))
                    } else {
                        assertEquals("Chào", content.bytes(5)!!.decodeToString())
                        iconQuery?.let { query ->
                            reply(encrypted(XiaomiCommands.command(7, 16) {
                                message(9, ProtoWriter().message(16, ProtoWriter().string(1, query)))
                            }))
                        }
                    }
                }
                7 to 1 -> assertNotNull(cmd.message.message(9)!!.message(4)!!.message(1))
                7 to 15 -> {
                    assertEquals(iconQuery, cmd.message.message(9)!!.message(14)!!.bytes(1)!!.decodeToString())
                    reply(encrypted(iconRequest.hexToBytes()))
                }
                20 to 0 -> {
                    val info = ref().uint(3, 123).uint(4, 1).string(5, "Đi đường")
                    reply(event(0, 1, ProtoWriter().message(1, info)))
                }
                20 to 1 -> {
                    val info = rpk!!.message(2)!!
                    assertEquals("test.nav", info.bytes(1)!!.decodeToString())
                    assertEquals(123L, info.long(2))
                    assertEquals(expectedFile.size.toLong(), info.long(3))
                    if (!ignoreInstall) reply(event(1, 3, ProtoWriter().uint(1, installCode)))
                }
                22 to 0 -> {
                    val request = cmd.message.message(24)!!.message(1)!!
                    assertEquals(expectedType.toLong(), request.long(1))
                    assertArrayEquals(md5, request.bytes(2))
                    assertEquals(expectedFile.size.toLong(), request.long(3))
                    val ack = ProtoWriter().bytes(1, md5).uint(2, errno).uint(4, resume.toLong())
                    chunkSize?.let { ack.uint(5, it.toLong()) }
                    reply(encrypted(XiaomiCommands.command(22, 0) { message(24, ProtoWriter().message(2, ack)) }))
                }
                20 to 3 -> {
                    checkRef(rpk!!.message(5)!!)
                    reply(encrypted(XiaomiCommands.command(20, 3)))
                }
                20 to 4 -> {
                    val launch = rpk!!.message(6)!!
                    checkRef(launch.message(1)!!)
                    assertEquals("test.nav", launch.bytes(2)!!.decodeToString())
                    if (respondToLaunch) reply(launched())
                }
                20 to 8 -> {
                    val msg = rpk!!.message(9)!!
                    checkRef(msg.message(1)!!)
                    message = msg.bytes(2)!!
                }
                20 to 7 -> {
                    val end = rpk!!.message(8)!!
                    checkRef(end.message(1)!!)
                    phoneStatuses += end.long(2)!!
                }
                else -> error("Unexpected command $cmd")
            }
        }

        private fun chunk(body: ByteArray, reply: (ByteArray) -> Unit) {
            val buf = ByteBuffer.wrap(body).order(LITTLE_ENDIAN)
            val total = buf.short.toInt() and 0xffff
            assertEquals(++parts, buf.short.toInt() and 0xffff)
            stream.write(body, 4, body.size - 4)
            if (parts < total) {
                assertEquals(chunkSize ?: 2048, body.size)
                return
            }
            val bytes = stream.toByteArray()
            val payload = ByteBuffer.wrap(bytes).order(LITTLE_ENDIAN)
            assertEquals(0, payload.get().toInt())
            assertEquals(expectedType, payload.get().toInt())
            assertArrayEquals(md5, ByteArray(16).also { payload.get(it) })
            assertEquals(expectedFile.size, payload.int)
            val tail = ByteArray(payload.remaining() - 4).also { payload.get(it) }
            assertArrayEquals(expectedFile, expectedFile.copyOf(resume) + tail)
            val crc = CRC32().apply { update(bytes, 0, bytes.size - 4) }
            assertEquals(crc.value.toInt(), payload.int)
            verified = true
            if (expectedType == 64) reply(event(2, 4, ProtoWriter().uint(1, 0)))
        }

        fun receive(bytes: ByteArray, reply: (ByteArray) -> Unit) {
            if (bytes[0] == 0xba.toByte()) {
                // Deliver the reply in two chunks to test buffering.
                val resp = SppPacketV1(0, true, false, 0, 0, 0, byteArrayOf(version.toByte(), 0)).encode()
                reply(resp.copyOf(5)); reply(resp.copyOfRange(5, resp.size))
                return
            }
            val p = SppPacketV2.decode(bytes)!!
            when (p.type) {
                SppPacketV2.TYPE_SESSION_CONFIG -> {
                    val config = if (version == 3) "0201030000030002020000800302000300040200803e".hexToBytes()
                        else byteArrayOf(2)
                    reply(SppPacketV2(SppPacketV2.TYPE_SESSION_CONFIG, 0, config).encode())
                }
                SppPacketV2.TYPE_ACK -> Unit
                SppPacketV2.TYPE_DATA -> {
                    assertEquals(expectedSeq++ and 255, p.sequence)
                    reply(SppPacketV2.ack(p.sequence).encode())
                    val op = p.payload[1].toInt()
                    var body = p.payload.copyOfRange(2, p.payload.size)
                    if (p.payload[0].toInt() == 2) {
                        assertEquals(1, op)
                        chunk(body, reply)
                        return
                    }
                    assertEquals(1, p.payload[0].toInt())
                    if (op == SppPacketV2.OPCODE_ENCRYPTED) body = XiaomiCrypto.ctr(keys!!.encryptionKey, body)
                    val cmd = XiaomiCommands.parse(body)!!
                    lastCommand = cmd
                    if (cmd.type == 1 && cmd.subtype == 26) {
                        phoneNonce = cmd.message.message(3)!!.message(30)!!.bytes(1)!!
                        val k = XiaomiCrypto.deriveSessionKeys(secret, phoneNonce, watchNonce)
                        keys = k
                        val hmac = XiaomiCrypto.hmacSha256(k.decryptionKey, watchNonce, phoneNonce)
                        val resp = XiaomiCommands.command(1, 26) {
                            message(3, ProtoWriter().message(31, ProtoWriter().bytes(1, watchNonce).bytes(2, hmac)))
                        }
                        reply(SppPacketV2.data(seq++, 1, 1, resp).encode())
                    } else if (cmd.type == 1 && cmd.subtype == 27) {
                        val k = keys!!
                        val confirm = cmd.message.message(3)!!.message(32)!!
                        check(confirm.bytes(1)!!.contentEquals(XiaomiCrypto.hmacSha256(k.encryptionKey, phoneNonce, watchNonce)))
                        receivedDeviceInfo = AesCcm.decrypt(
                            k.encryptionKey, XiaomiCrypto.ccmNonce(k.encryptionNonce, 0), confirm.bytes(2)!!
                        )
                        checkNotNull(receivedDeviceInfo)
                        reply(SppPacketV2.data(seq++, 1, 1, XiaomiCommands.command(1, 27)).encode())
                    } else {
                        assertEquals(2, op)
                        appCommand(cmd, reply)
                    }
                }
            }
        }
    }
}
