package com.dronecontrol.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dronecontrol.ui.components.InfoRow
import com.dronecontrol.ui.components.Panel
import com.dronecontrol.ui.components.RowDivider
import com.dronecontrol.ui.components.ScreenHeader
import com.dronecontrol.ui.components.SectionLabel
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType
import com.dronecontrol.viewmodel.DroneUiState
import com.dronecontrol.viewmodel.DroneViewModel

@Composable
fun SettingsScreen(
    uiState: DroneUiState,
    viewModel: DroneViewModel,
    modifier: Modifier = Modifier
) {
    val colors = GcsTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
    ) {
        ScreenHeader(title = "Settings")

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            SectionLabel("Appearance")
            Panel(padding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Dark theme", style = GcsType.body, color = colors.textPrimary)
                        Text("Easier on the eyes; use light in bright sun", style = GcsType.caption, color = colors.textMuted)
                    }
                    Switch(
                        checked = uiState.isDarkMode,
                        onCheckedChange = { viewModel.setDarkMode(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.textMuted,
                            uncheckedTrackColor = colors.surfaceRaised,
                            uncheckedBorderColor = colors.surfaceRaised
                        )
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Safety built into the app")
            Panel(padding = 16.dp) {
                InfoRow("Arming in Stabilize / Acro", "Blocked")
                RowDivider()
                InfoRow("Stick commands sent in", "Alt hold, Hold, Pos hold")
                RowDivider()
                InfoRow("Releasing a button", "Hover in place")
                RowDivider()
                InfoRow("Link lost warning", "After 3 s")
                RowDivider()
                InfoRow("Disconnect while armed", "Blocked")
                RowDivider()
                InfoRow("Takeoff height", "2 – 50 m")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Battery, GPS and link-loss failsafes (return home / land) are set on the flight controller: " +
                        "FS_GCS_ENABLE, BATT_FS_LOW_ACT, BATT_LOW_VOLT. See esp32_bridge/README.md.",
                    style = GcsType.caption,
                    color = colors.textMuted
                )
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Direction pad")
            Panel(padding = 16.dp) {
                InfoRow("Climb / descend", "35% / 30% stick")
                RowDivider()
                InfoRow("Move", "40% stick")
                RowDivider()
                InfoRow("Turn", "50% stick")
                RowDivider()
                InfoRow("Units", "Metric")
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("About")
            Panel(padding = 16.dp) {
                InfoRow("App", "DroneControl")
                RowDivider()
                InfoRow("Version", "1.0.0")
                RowDivider()
                InfoRow("Flight controller", "ArduPilot (ArduCopter)")
                RowDivider()
                InfoRow("Bridge", "ESP32 · Wi-Fi or Bluetooth")
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
