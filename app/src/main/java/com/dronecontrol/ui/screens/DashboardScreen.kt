package com.dronecontrol.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.ConnectionType
import com.dronecontrol.ui.components.GcsShapes
import com.dronecontrol.ui.components.InfoRow
import com.dronecontrol.ui.components.Metric
import com.dronecontrol.ui.components.ModeSelectorDialog
import com.dronecontrol.ui.components.Panel
import com.dronecontrol.ui.components.PrimaryButton
import com.dronecontrol.ui.components.RowDivider
import com.dronecontrol.ui.components.SectionLabel
import com.dronecontrol.ui.components.SegmentOption
import com.dronecontrol.ui.components.SegmentedControl
import com.dronecontrol.ui.components.SimulationBadge
import com.dronecontrol.ui.components.StatusPill
import com.dronecontrol.ui.components.TonalButton
import com.dronecontrol.ui.components.UiStatus
import com.dronecontrol.ui.components.friendlyName
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType
import com.dronecontrol.viewmodel.DroneUiState
import com.dronecontrol.viewmodel.DroneViewModel
import java.util.Locale

/** Link options in display order (index = segmented-control position). */
internal val linkOptions = listOf(
    ConnectionType.SIMULATOR to SegmentOption("Simulator", Icons.Default.Computer),
    ConnectionType.WIFI to SegmentOption("Wi-Fi", Icons.Default.Wifi),
    ConnectionType.BLUETOOTH to SegmentOption("Bluetooth", Icons.Default.Bluetooth)
)

internal fun linkSummary(uiState: DroneUiState): String = when (uiState.activeConnectionType) {
    ConnectionType.SIMULATOR -> "Built-in simulator. No hardware needed."
    ConnectionType.WIFI -> "ESP32 at ${uiState.ipAddress}:${uiState.portString}"
    ConnectionType.BLUETOOTH -> "Paired device \"${uiState.bluetoothAddress}\""
}

/**
 * Home: what state the drone is in, whether it is ready to fly, and the way into the cockpit.
 */
@Composable
fun DashboardScreen(
    uiState: DroneUiState,
    viewModel: DroneViewModel,
    onOpenConnection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetry = uiState.telemetry
    val colors = GcsTheme.colors
    val state = uiState.connectionState
    val linked = state.canSendCommands

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        // ---------------------------------------------------------------- header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 24.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("DroneControl", style = GcsType.label, color = colors.textMuted, modifier = Modifier.weight(1f))
            if (uiState.isSimulation) SimulationBadge()
        }
        Text(
            UiStatus.vehicleHeadline(state, telemetry),
            style = GcsType.display,
            color = if (state == ConnectionState.ERROR) colors.danger else colors.textPrimary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(Modifier.height(12.dp))
        if (linked) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                StatusPill(
                    text = telemetry.flightMode.friendlyName,
                    color = colors.accent,
                    icon = Icons.Outlined.Tune,
                    onClick = { viewModel.openModeSelector() }
                )
                if (!uiState.isSimulation) {
                    StatusPill(UiStatus.linkTypeName(uiState.activeConnectionType), UiStatus.linkColor(state))
                }
            }
        } else {
            Text(
                if (state == ConnectionState.CONNECTING) "Waiting for the drone to answer"
                else "Pick a link below and connect",
                style = GcsType.body,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        Spacer(Modifier.height(20.dp))

        // ---------------------------------------------------------------- live numbers
        Panel {
            Row(modifier = Modifier.fillMaxWidth()) {
                Metric(
                    label = "Battery",
                    value = if (!linked || telemetry.batteryPercentage < 0) "--" else "${telemetry.batteryPercentage}",
                    unit = "%",
                    valueColor = if (linked) UiStatus.batteryColor(telemetry.batteryPercentage) else colors.textPrimary,
                    large = true,
                    modifier = Modifier.weight(1f)
                )
                Metric(
                    label = "Altitude",
                    value = if (linked) String.format(Locale.US, "%.1f", telemetry.relativeAltitude) else "--",
                    unit = "m",
                    large = true,
                    modifier = Modifier.weight(1f)
                )
                Metric(
                    label = "Speed",
                    value = if (linked) String.format(Locale.US, "%.1f", telemetry.groundSpeed) else "--",
                    unit = "m/s",
                    large = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // ---------------------------------------------------------------- readiness
        SectionLabel("Pre-flight")
        Panel(padding = 16.dp) {
            InfoRow(
                label = "Link",
                value = UiStatus.linkStateName(state),
                icon = Icons.Outlined.Link,
                statusColor = UiStatus.linkColor(state)
            )
            RowDivider(inset = 34.dp)
            InfoRow(
                label = "GPS",
                value = if (linked) UiStatus.gpsText(telemetry) else "--",
                icon = Icons.Outlined.GpsFixed,
                statusColor = if (linked) UiStatus.gpsColor(telemetry) else null
            )
            RowDivider(inset = 34.dp)
            InfoRow(
                label = "Battery",
                value = if (linked) UiStatus.batteryText(telemetry) else "--",
                icon = Icons.Outlined.BatteryChargingFull,
                statusColor = if (linked) UiStatus.batteryColor(telemetry.batteryPercentage) else null
            )
        }

        Spacer(Modifier.height(24.dp))

        // ---------------------------------------------------------------- connection
        SectionLabel("Connection") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(GcsShapes.pill)
                    .clickable(onClick = onOpenConnection)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Details", style = GcsType.label, color = colors.accent)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
            }
        }
        Panel(padding = 16.dp) {
            SegmentedControl(
                options = linkOptions.map { it.second },
                selectedIndex = linkOptions.indexOfFirst { it.first == uiState.activeConnectionType },
                onSelect = { viewModel.setConnectionType(linkOptions[it].first) }
            )
            Spacer(Modifier.height(14.dp))
            Text(linkSummary(uiState), style = GcsType.body, color = colors.textSecondary, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.height(14.dp))
            if (state == ConnectionState.DISCONNECTED) {
                PrimaryButton("Connect", onClick = { viewModel.toggleConnect() }, height = 50.dp)
            } else {
                TonalButton(
                    text = when (state) {
                        ConnectionState.CONNECTING -> "Cancel"
                        else -> "Disconnect"
                    },
                    onClick = { viewModel.toggleConnect() },
                    tint = colors.danger,
                    modifier = Modifier.fillMaxWidth(),
                    height = 50.dp
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        // ---------------------------------------------------------------- main action
        // Only the next logical step is highlighted: connect first, then fly.
        if (linked) {
            PrimaryButton(
                text = "Open flight controls",
                icon = Icons.Outlined.Flight,
                onClick = { viewModel.openCockpit() },
                height = 60.dp
            )
        } else {
            TonalButton(
                text = "Open flight controls",
                icon = Icons.Outlined.Flight,
                onClick = { viewModel.openCockpit() },
                modifier = Modifier.fillMaxWidth(),
                height = 60.dp
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                if (linked) "Turn your phone sideways to fly" else "Connect first to send commands",
                style = GcsType.caption,
                color = colors.textMuted
            )
        }
        Spacer(Modifier.height(28.dp))
    }

    if (uiState.isModeSelectorOpen) {
        ModeSelectorDialog(
            currentMode = telemetry.flightMode,
            onSelectMode = { mode -> viewModel.selectFlightMode(mode) },
            onDismiss = { viewModel.dismissModeSelector() }
        )
    }
}
