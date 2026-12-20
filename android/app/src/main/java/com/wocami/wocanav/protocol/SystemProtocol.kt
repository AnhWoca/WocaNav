package com.wocami.wocanav.protocol

/*
 * Gadgetbridge wire references:
 * https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/service/devices/xiaomi/services/XiaomiSystemService.java
 * https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/GBProtobufGenerator/src/main/proto/xiaomi.proto
 * https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/GBProtobufGenerator/src/main/proto/xiaomi/wear_system.proto
 */
internal object SystemProtocol {
    private const val TYPE = 2
    const val CMD_BATTERY = 1
    private const val CMD_DEVICE_STATE_GET = 78
    private const val CMD_DEVICE_STATE = 79

    fun batteryRequest() = XiaomiCommands.command(TYPE, CMD_BATTERY)

    // Some models send charger changes separately from the level.
    data class BatteryUpdate(val level: Int?, val charging: Boolean?)

    private fun chargingState(state: Long?) = when (state) {
        1L -> true
        2L, 3L -> false
        else -> null
    }

    fun battery(cmd: XiaomiCommands.Parsed): BatteryUpdate? {
        if (cmd.type != TYPE || (cmd.status() ?: 0) != 0L) return null
        return runCatching {
            val system = cmd.message.message(4) ?: return null
            val level: Long?
            val charging: Boolean?
            when (cmd.subtype) {
                CMD_BATTERY -> {
                    val battery = system.message(2)?.message(1) ?: return null
                    level = battery.long(1)
                    charging = chargingState(battery.long(2))
                }
                CMD_DEVICE_STATE_GET -> {
                    val basic = system.message(48) ?: return null
                    level = basic.long(2)
                    charging = basic.long(1)?.let { it != 0L }
                }
                CMD_DEVICE_STATE -> {
                    level = null
                    charging = chargingState(system.message(49)?.long(1))
                }
                else -> return null
            }
            if (level == null && charging == null) return null
            if (level != null && level !in 0L..100L) return null
            BatteryUpdate(level?.toInt(), charging)
        }.getOrNull()
    }
}
