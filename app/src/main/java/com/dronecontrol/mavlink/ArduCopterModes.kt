package com.dronecontrol.mavlink

import com.dronecontrol.data.FlightMode

/**
 * ArduCopter custom_mode numbers (COPTER_MODE enum in ardupilotmega.xml) and their mapping
 * to the app's [FlightMode].
 */
object ArduCopterModes {
    const val STABILIZE = 0L
    const val ACRO = 1L
    const val ALT_HOLD = 2L
    const val AUTO = 3L
    const val GUIDED = 4L
    const val LOITER = 5L
    const val RTL = 6L
    const val CIRCLE = 7L
    const val LAND = 9L
    const val POSHOLD = 16L
    const val BRAKE = 17L
    const val SMART_RTL = 21L
    const val AUTO_RTL = 27L

    /** App mode -> ArduCopter custom_mode. null = no ArduCopter equivalent. */
    fun toCustomMode(mode: FlightMode): Long? = when (mode) {
        FlightMode.STABILIZE -> STABILIZE
        FlightMode.ALT_HOLD -> ALT_HOLD
        FlightMode.POS_HOLD -> POSHOLD
        FlightMode.HOLD -> LOITER
        FlightMode.AUTO -> AUTO
        FlightMode.GUIDED -> GUIDED
        FlightMode.RTL -> RTL
        FlightMode.LAND -> LAND
        FlightMode.MANUAL -> null // ArduCopter has no MANUAL mode
        FlightMode.OTHER -> null
    }

    fun fromCustomMode(customMode: Long): FlightMode = when (customMode) {
        STABILIZE -> FlightMode.STABILIZE
        ACRO -> FlightMode.MANUAL
        ALT_HOLD -> FlightMode.ALT_HOLD
        AUTO -> FlightMode.AUTO
        GUIDED -> FlightMode.GUIDED
        LOITER -> FlightMode.HOLD
        RTL, SMART_RTL, AUTO_RTL -> FlightMode.RTL
        LAND -> FlightMode.LAND
        POSHOLD -> FlightMode.POS_HOLD
        else -> FlightMode.OTHER
    }

    /**
     * Modes where a centred throttle stick means "hold altitude", so streaming neutral or small
     * stick inputs is safe. In manual-throttle modes (STABILIZE, ACRO, ...) a centred throttle is
     * 50 % motor power, so the app must never send stick data there.
     */
    private val SAFE_STREAM_MODES = setOf(ALT_HOLD, AUTO, GUIDED, LOITER, RTL, CIRCLE, LAND, POSHOLD, BRAKE, SMART_RTL, AUTO_RTL)

    /** Modes where the pilot's sticks actually fly the vehicle (app direction pad works). */
    private val PILOT_STICK_MODES = setOf(ALT_HOLD, LOITER, POSHOLD)

    fun isSafeForStickStream(customMode: Long): Boolean = customMode in SAFE_STREAM_MODES

    fun acceptsPilotSticks(customMode: Long): Boolean = customMode in PILOT_STICK_MODES
}
