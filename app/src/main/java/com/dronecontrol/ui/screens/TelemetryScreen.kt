package com.dronecontrol.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.dronecontrol.ui.components.GcsShapes
import com.dronecontrol.ui.components.InfoRow
import com.dronecontrol.ui.components.Metric
import com.dronecontrol.ui.components.Panel
import com.dronecontrol.ui.components.RowDivider
import com.dronecontrol.ui.components.ScreenHeader
import com.dronecontrol.ui.components.SectionLabel
import com.dronecontrol.ui.components.SimulationBadge
import com.dronecontrol.ui.components.UiStatus
import com.dronecontrol.ui.components.friendlyName
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.utils.Formatters
import com.dronecontrol.viewmodel.DroneUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelemetryScreen(
    uiState: DroneUiState,
    modifier: Modifier = Modifier
) {
    val t = uiState.telemetry
    val colors = GcsTheme.colors
    val linked = uiState.connectionState.canSendCommands

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
    ) {
        ScreenHeader(
            title = "Telemetry",
            subtitle = UiStatus.linkStateName(uiState.connectionState),
            trailing = { if (uiState.isSimulation) SimulationBadge() }
        )

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            // Battery
            SectionLabel("Battery")
            Panel {
                Row {
                    Metric(
                        "Remaining",
                        if (t.batteryPercentage < 0) "--" else "${t.batteryPercentage}",
                        "%",
                        Modifier.weight(1f),
                        valueColor = if (linked) UiStatus.batteryColor(t.batteryPercentage) else colors.textPrimary,
                        large = true
                    )
                    Metric("Voltage", String.format(Locale.US, "%.1f", t.batteryVoltage), "V", Modifier.weight(1f), large = true)
                    Metric(
                        "Current",
                        if (t.batteryCurrent < 0f) "--" else String.format(Locale.US, "%.1f", t.batteryCurrent),
                        "A",
                        Modifier.weight(1f),
                        large = true
                    )
                }
                Spacer(Modifier.height(16.dp))
                BatteryBar(t.batteryPercentage, if (linked) UiStatus.batteryColor(t.batteryPercentage) else colors.textMuted)
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Position")
            Panel(padding = 16.dp) {
                InfoRow("GPS", UiStatus.gpsText(t), statusColor = if (linked) UiStatus.gpsColor(t) else colors.textMuted)
                RowDivider()
                InfoRow("Latitude", Formatters.formatCoordinate(t.latitude))
                RowDivider()
                InfoRow("Longitude", Formatters.formatCoordinate(t.longitude))
                RowDivider()
                InfoRow("Altitude above home", Formatters.formatAltitude(t.relativeAltitude))
                RowDivider()
                InfoRow("Altitude above sea level", Formatters.formatAltitude(t.altitude))
                RowDivider()
                InfoRow("Distance to home", if (t.hasHome) Formatters.formatDistance(t.distanceToHome) else "Not set")
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Motion")
            Panel(padding = 16.dp) {
                InfoRow("Heading", "${Formatters.formatHeading(t.heading)} ${Formatters.getCardinalDirection(t.heading)}")
                RowDivider()
                InfoRow("Ground speed", Formatters.formatSpeed(t.groundSpeed))
                RowDivider()
                InfoRow("Climb rate", String.format(Locale.US, "%+.1f m/s", t.verticalSpeed))
                RowDivider()
                InfoRow("Roll", String.format(Locale.US, "%+.0f°", t.roll))
                RowDivider()
                InfoRow("Pitch", String.format(Locale.US, "%+.0f°", t.pitch))
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Autopilot")
            Panel(padding = 16.dp) {
                InfoRow("Flight mode", if (linked) t.flightMode.friendlyName else "--")
                RowDivider()
                InfoRow(
                    "Motors",
                    if (t.isArmed) "Armed" else "Disarmed",
                    valueColor = if (t.isArmed) colors.danger else colors.textPrimary
                )
                RowDivider()
                InfoRow("Link", UiStatus.linkStateName(uiState.connectionState), statusColor = UiStatus.linkColor(uiState.connectionState))
                RowDivider()
                InfoRow("Last update", SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(t.timestamp)))
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun BatteryBar(percent: Int, color: androidx.compose.ui.graphics.Color) {
    val colors = GcsTheme.colors
    val fraction = (percent.coerceAtLeast(0) / 100f).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(GcsShapes.pill)
            .background(colors.surfaceRaised)
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .clip(GcsShapes.pill)
                    .background(color)
            )
        }
    }
}
