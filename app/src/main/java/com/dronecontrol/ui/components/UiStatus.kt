package com.dronecontrol.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.ConnectionType
import com.dronecontrol.data.GpsFix
import com.dronecontrol.data.Telemetry
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.utils.Formatters

/** One vocabulary for status across all screens. */
object UiStatus {

    fun linkTypeName(type: ConnectionType): String = when (type) {
        ConnectionType.SIMULATOR -> "Simulator"
        ConnectionType.WIFI -> "Wi-Fi"
        ConnectionType.BLUETOOTH -> "Bluetooth"
    }

    fun linkStateName(state: ConnectionState): String = when (state) {
        ConnectionState.CONNECTED -> "Connected"
        ConnectionState.CONNECTING -> "Connecting…"
        ConnectionState.DISCONNECTING -> "Disconnecting…"
        ConnectionState.ERROR -> "Link lost"
        ConnectionState.DISCONNECTED -> "Not connected"
    }

    @Composable
    fun linkColor(state: ConnectionState): Color {
        val c = GcsTheme.colors
        return when (state) {
            ConnectionState.CONNECTED -> c.success
            ConnectionState.ERROR -> c.danger
            ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> c.warning
            ConnectionState.DISCONNECTED -> c.textMuted
        }
    }

    fun gpsGood(t: Telemetry) = t.gpsFix >= GpsFix.FIX_3D && t.satelliteCount >= 8

    fun gpsText(t: Telemetry): String = when (t.gpsFix) {
        GpsFix.NO_GPS -> "No GPS"
        GpsFix.NO_FIX -> "No fix · ${t.satelliteCount} sats"
        GpsFix.FIX_2D -> "2D fix · ${t.satelliteCount} sats"
        GpsFix.FIX_3D -> "3D fix · ${t.satelliteCount} sats"
        GpsFix.DGPS -> "DGPS · ${t.satelliteCount} sats"
        GpsFix.RTK_FLOAT -> "RTK float · ${t.satelliteCount} sats"
        GpsFix.RTK_FIXED -> "RTK fixed · ${t.satelliteCount} sats"
    }

    @Composable
    fun gpsColor(t: Telemetry): Color {
        val c = GcsTheme.colors
        return when {
            gpsGood(t) -> c.success
            t.gpsFix >= GpsFix.FIX_2D -> c.warning
            else -> c.danger
        }
    }

    fun batteryText(t: Telemetry): String =
        if (t.batteryPercentage < 0) Formatters.formatVoltage(t.batteryVoltage)
        else "${t.batteryPercentage}% · ${Formatters.formatVoltage(t.batteryVoltage)}"

    @Composable
    fun batteryColor(pct: Int): Color {
        val c = GcsTheme.colors
        return when {
            pct < 0 -> c.warning   // unknown
            pct <= 20 -> c.danger
            pct <= 40 -> c.warning
            else -> c.success
        }
    }

    /** Headline describing the vehicle, e.g. "Ready", "Armed", "Flying". */
    fun vehicleHeadline(state: ConnectionState, t: Telemetry): String = when (state) {
        ConnectionState.DISCONNECTED -> "Not connected"
        ConnectionState.CONNECTING -> "Connecting…"
        ConnectionState.DISCONNECTING -> "Disconnecting…"
        ConnectionState.ERROR -> "Link lost"
        ConnectionState.CONNECTED -> when {
            t.isAirborne -> "Flying"
            t.isArmed -> "Armed"
            else -> "Ready"
        }
    }
}
