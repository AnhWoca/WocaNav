package com.wocami.wocanav.protocol

import com.wocami.wocanav.protocol.SystemProtocol.BatteryUpdate
import org.junit.Assert.*
import org.junit.Test

class SystemProtocolTest {
    private fun parse(hex: String) = SystemProtocol.battery(XiaomiCommands.parse(hex.hexToBytes())!!)

    @Test fun requestHasNoSystemPayload() {
        assertEquals("08021001", SystemProtocol.batteryRequest().toHex())
    }

    @Test fun responseAndUnsolicitedBatteryHaveTheSameEnvelope() {
        // Response with status 0, then a push with no status or pending request.
        assertEquals(BatteryUpdate(82, false), parse("08021001220812060a0408521002a00600"))
        assertEquals(BatteryUpdate(15, true), parse("08021001220812060a04080f1001"))
        assertEquals(BatteryUpdate(100, false), parse("08021001220812060a0408641003"))
        assertEquals(BatteryUpdate(0, null), parse("08021001220612040a020800"))
    }

    @Test fun deviceStateCanReportLevelOrOnlyAChargerChange() {
        assertEquals(BatteryUpdate(82, true), parse("0802104e220b8203080801105218012000"))
        assertEquals(BatteryUpdate(null, false), parse("0802104f22058a03020802"))
        assertEquals(BatteryUpdate(null, true), parse("0802104f22058a03020801"))
        assertNull(parse("0802104f22058a03021001"))
    }

    @Test fun rejectsInvalidLevelsErrorsAndUnrelatedOrBrokenCommands() {
        assertNull(parse("08021001220812060a0408651002"))
        assertNull(parse("08021001220812060a0408521002a00601"))
        assertNull(parse("08071001220812060a0408521002"))
        assertNull(parse("08021003220812060a0408521002"))
        assertNull(parse("08021001"))
        assertNull(parse("08021001220512030a0108"))
        assertNull(parse("08021001220412020a00"))
    }
}
