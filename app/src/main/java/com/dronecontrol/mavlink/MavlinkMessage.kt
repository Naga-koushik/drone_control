package com.dronecontrol.mavlink

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Constants from the MAVLink common / ardupilotmega dialects. */
object MavlinkIds {
    const val STX_V1 = 0xFE
    const val STX_V2 = 0xFD

    /** ArduPilot only accepts stick overrides from SYSID_MYGCS (default 255). */
    const val GCS_SYSTEM_ID = 255
    const val GCS_COMPONENT_ID = 190 // MAV_COMP_ID_MISSIONPLANNER

    const val MSG_HEARTBEAT = 0
    const val MSG_SYS_STATUS = 1
    const val MSG_GPS_RAW_INT = 24
    const val MSG_ATTITUDE = 30
    const val MSG_GLOBAL_POSITION_INT = 33
    const val MSG_REQUEST_DATA_STREAM = 66
    const val MSG_MANUAL_CONTROL = 69
    const val MSG_VFR_HUD = 74
    const val MSG_COMMAND_LONG = 76
    const val MSG_COMMAND_ACK = 77
    const val MSG_HOME_POSITION = 242
    const val MSG_STATUSTEXT = 253

    const val MAV_TYPE_GCS = 6
    const val MAV_AUTOPILOT_ARDUPILOTMEGA = 3
    const val MAV_AUTOPILOT_INVALID = 8
    const val MAV_MODE_FLAG_SAFETY_ARMED = 0x80
    const val MAV_MODE_FLAG_CUSTOM_MODE_ENABLED = 0x01
    const val MAV_STATE_ACTIVE = 4

    /** MAV_TYPE values flown by ArduCopter. */
    val COPTER_TYPES = setOf(
        2,  // QUADROTOR
        3,  // COAXIAL
        4,  // HELICOPTER
        13, // HEXAROTOR
        14, // OCTOROTOR
        15, // TRICOPTER
        29  // DODECAROTOR
    )

    const val CMD_NAV_TAKEOFF = 22
    const val CMD_DO_SET_MODE = 176
    const val CMD_COMPONENT_ARM_DISARM = 400
    const val CMD_REQUEST_MESSAGE = 512

    const val STREAM_EXTENDED_STATUS = 2 // SYS_STATUS, GPS_RAW_INT
    const val STREAM_POSITION = 6        // GLOBAL_POSITION_INT
    const val STREAM_EXTRA1 = 10         // ATTITUDE
    const val STREAM_EXTRA2 = 11         // VFR_HUD

    fun commandResultName(result: Int): String = when (result) {
        0 -> "ACCEPTED"
        1 -> "TEMPORARILY REJECTED"
        2 -> "DENIED"
        3 -> "UNSUPPORTED"
        4 -> "FAILED"
        5 -> "IN PROGRESS"
        6 -> "CANCELLED"
        else -> "RESULT $result"
    }
}

/** Wire definition needed to validate a message: CRC extra and base (MAVLink 1) length. */
data class MavlinkMessageSpec(val id: Int, val crcExtra: Int, val length: Int)

object MavlinkMessageSpecs {
    // Values verified against pymavlink's generated ardupilotmega dialect.
    private val specs = listOf(
        MavlinkMessageSpec(MavlinkIds.MSG_HEARTBEAT, 50, 9),
        MavlinkMessageSpec(MavlinkIds.MSG_SYS_STATUS, 124, 31),
        MavlinkMessageSpec(MavlinkIds.MSG_GPS_RAW_INT, 24, 30),
        MavlinkMessageSpec(MavlinkIds.MSG_ATTITUDE, 39, 28),
        MavlinkMessageSpec(MavlinkIds.MSG_GLOBAL_POSITION_INT, 104, 28),
        MavlinkMessageSpec(MavlinkIds.MSG_REQUEST_DATA_STREAM, 148, 6),
        MavlinkMessageSpec(MavlinkIds.MSG_MANUAL_CONTROL, 243, 11),
        MavlinkMessageSpec(MavlinkIds.MSG_VFR_HUD, 20, 20),
        MavlinkMessageSpec(MavlinkIds.MSG_COMMAND_LONG, 152, 33),
        MavlinkMessageSpec(MavlinkIds.MSG_COMMAND_ACK, 143, 3),
        MavlinkMessageSpec(MavlinkIds.MSG_HOME_POSITION, 104, 52),
        MavlinkMessageSpec(MavlinkIds.MSG_STATUSTEXT, 83, 51)
    ).associateBy { it.id }

    fun forId(id: Int): MavlinkMessageSpec? = specs[id]
}

/** Decoded inbound messages the app uses. */
sealed class MavlinkMessage {
    data class Heartbeat(
        val customMode: Long,
        val type: Int,
        val autopilot: Int,
        val baseMode: Int,
        val systemStatus: Int
    ) : MavlinkMessage() {
        val isArmed: Boolean get() = (baseMode and MavlinkIds.MAV_MODE_FLAG_SAFETY_ARMED) != 0
    }

    data class SysStatus(
        val voltageMillivolts: Int,   // UINT16_MAX = unknown
        val currentCentiamps: Int,    // -1 = unknown
        val batteryRemaining: Int     // -1 = unknown
    ) : MavlinkMessage()

    data class GpsRawInt(val fixType: Int, val satellitesVisible: Int) : MavlinkMessage()

    data class Attitude(val rollRad: Float, val pitchRad: Float, val yawRad: Float) : MavlinkMessage()

    data class GlobalPositionInt(
        val latE7: Int,
        val lonE7: Int,
        val altMm: Int,
        val relativeAltMm: Int,
        val vxCms: Int,
        val vyCms: Int,
        val vzCms: Int,
        val headingCdeg: Int          // UINT16_MAX = unknown
    ) : MavlinkMessage()

    data class VfrHud(val groundSpeed: Float, val climb: Float, val heading: Int) : MavlinkMessage()

    data class CommandAck(val command: Int, val result: Int) : MavlinkMessage()

    data class HomePosition(val latE7: Int, val lonE7: Int, val altMm: Int) : MavlinkMessage()

    data class StatusText(val severity: Int, val text: String) : MavlinkMessage()

    companion object {
        fun decode(packet: MavlinkPacket): MavlinkMessage? {
            val b = packet.payloadBuffer()
            return when (packet.messageId) {
                MavlinkIds.MSG_HEARTBEAT -> Heartbeat(
                    customMode = b.getInt(0).toLong() and 0xFFFFFFFFL,
                    type = b.get(4).toInt() and 0xFF,
                    autopilot = b.get(5).toInt() and 0xFF,
                    baseMode = b.get(6).toInt() and 0xFF,
                    systemStatus = b.get(7).toInt() and 0xFF
                )
                MavlinkIds.MSG_SYS_STATUS -> SysStatus(
                    voltageMillivolts = b.getShort(14).toInt() and 0xFFFF,
                    currentCentiamps = b.getShort(16).toInt(),
                    batteryRemaining = b.get(30).toInt()
                )
                MavlinkIds.MSG_GPS_RAW_INT -> GpsRawInt(
                    fixType = b.get(28).toInt() and 0xFF,
                    satellitesVisible = b.get(29).toInt() and 0xFF
                )
                MavlinkIds.MSG_ATTITUDE -> Attitude(
                    rollRad = b.getFloat(4),
                    pitchRad = b.getFloat(8),
                    yawRad = b.getFloat(12)
                )
                MavlinkIds.MSG_GLOBAL_POSITION_INT -> GlobalPositionInt(
                    latE7 = b.getInt(4),
                    lonE7 = b.getInt(8),
                    altMm = b.getInt(12),
                    relativeAltMm = b.getInt(16),
                    vxCms = b.getShort(20).toInt(),
                    vyCms = b.getShort(22).toInt(),
                    vzCms = b.getShort(24).toInt(),
                    headingCdeg = b.getShort(26).toInt() and 0xFFFF
                )
                MavlinkIds.MSG_VFR_HUD -> VfrHud(
                    groundSpeed = b.getFloat(4),
                    climb = b.getFloat(12),
                    heading = b.getShort(16).toInt()
                )
                MavlinkIds.MSG_COMMAND_ACK -> CommandAck(
                    command = b.getShort(0).toInt() and 0xFFFF,
                    result = b.get(2).toInt() and 0xFF
                )
                MavlinkIds.MSG_HOME_POSITION -> HomePosition(
                    latE7 = b.getInt(0),
                    lonE7 = b.getInt(4),
                    altMm = b.getInt(8)
                )
                MavlinkIds.MSG_STATUSTEXT -> {
                    val raw = packet.payload.copyOfRange(1, 51)
                    val end = raw.indexOf(0.toByte()).let { if (it < 0) raw.size else it }
                    StatusText(
                        severity = packet.payload[0].toInt() and 0xFF,
                        text = String(raw, 0, end, Charsets.US_ASCII).trim()
                    )
                }
                else -> null
            }
        }
    }
}

/** Payload builders for outbound messages (frame with [MavlinkEncoder.encode]). */
object MavlinkPayloads {
    private fun buffer(size: Int): ByteBuffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    /** GCS heartbeat: required for ArduPilot's GCS failsafe and to be recognised as a GCS. */
    fun gcsHeartbeat(): ByteArray = buffer(9).apply {
        putInt(0, 0)                                     // custom_mode
        put(4, MavlinkIds.MAV_TYPE_GCS.toByte())         // type
        put(5, MavlinkIds.MAV_AUTOPILOT_INVALID.toByte())// autopilot
        put(6, 0.toByte())                               // base_mode
        put(7, MavlinkIds.MAV_STATE_ACTIVE.toByte())     // system_status
        put(8, 3.toByte())                               // mavlink_version
    }.array()

    fun commandLong(
        targetSystem: Int,
        targetComponent: Int,
        command: Int,
        p1: Float = 0f, p2: Float = 0f, p3: Float = 0f, p4: Float = 0f,
        p5: Float = 0f, p6: Float = 0f, p7: Float = 0f,
        confirmation: Int = 0
    ): ByteArray = buffer(33).apply {
        putFloat(0, p1); putFloat(4, p2); putFloat(8, p3); putFloat(12, p4)
        putFloat(16, p5); putFloat(20, p6); putFloat(24, p7)
        putShort(28, command.toShort())
        put(30, targetSystem.toByte())
        put(31, targetComponent.toByte())
        put(32, confirmation.toByte())
    }.array()

    fun requestDataStream(targetSystem: Int, targetComponent: Int, streamId: Int, rateHz: Int, start: Boolean): ByteArray =
        buffer(6).apply {
            putShort(0, rateHz.toShort())
            put(2, targetSystem.toByte())
            put(3, targetComponent.toByte())
            put(4, streamId.toByte())
            put(5, (if (start) 1 else 0).toByte())
        }.array()

    /**
     * MANUAL_CONTROL. x = pitch (+forward), y = roll (+right), r = yaw (+clockwise): -1000..1000.
     * z = throttle 0..1000 where 500 is centre stick (hover in altitude-holding modes).
     */
    fun manualControl(target: Int, x: Int, y: Int, z: Int, r: Int): ByteArray = buffer(11).apply {
        putShort(0, x.coerceIn(-1000, 1000).toShort())
        putShort(2, y.coerceIn(-1000, 1000).toShort())
        putShort(4, z.coerceIn(0, 1000).toShort())
        putShort(6, r.coerceIn(-1000, 1000).toShort())
        putShort(8, 0.toShort())    // buttons
        put(10, target.toByte())
    }.array()
}
