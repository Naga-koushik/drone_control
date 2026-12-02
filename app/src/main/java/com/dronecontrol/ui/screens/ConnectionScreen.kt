package com.dronecontrol.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dronecontrol.data.ConnectionState
import com.dronecontrol.data.ConnectionType
import com.dronecontrol.ui.components.CircleIconButton
import com.dronecontrol.ui.components.GcsShapes
import com.dronecontrol.ui.components.GcsTextField
import com.dronecontrol.ui.components.InfoRow
import com.dronecontrol.ui.components.Panel
import com.dronecontrol.ui.components.PrimaryButton
import com.dronecontrol.ui.components.RowDivider
import com.dronecontrol.ui.components.ScreenHeader
import com.dronecontrol.ui.components.SectionLabel
import com.dronecontrol.ui.components.SegmentedControl
import com.dronecontrol.ui.components.TonalButton
import com.dronecontrol.ui.components.UiStatus
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType
import com.dronecontrol.viewmodel.DroneUiState
import com.dronecontrol.viewmodel.DroneViewModel

@Composable
fun ConnectionScreen(
    uiState: DroneUiState,
    viewModel: DroneViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GcsTheme.colors
    val state = uiState.connectionState
    val type = uiState.activeConnectionType
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.consoleLogs.size) {
        if (uiState.consoleLogs.isNotEmpty()) listState.animateScrollToItem(uiState.consoleLogs.size - 1)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        ScreenHeader(
            title = "Connection",
            leading = { CircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack) }
        )

        Column(modifier = Modifier.padding(horizontal = 16.dp).weight(1f)) {
            Panel(padding = 16.dp) {
                SegmentedControl(
                    options = linkOptions.map { it.second },
                    selectedIndex = linkOptions.indexOfFirst { it.first == type },
                    onSelect = { viewModel.setConnectionType(linkOptions[it].first) }
                )
                Spacer(Modifier.height(16.dp))

                AnimatedVisibility(visible = type == ConnectionType.WIFI) {
                    Column {
                        GcsTextField(uiState.ipAddress, { viewModel.updateIpAddress(it) }, "ESP32 IP address", placeholder = "192.168.4.1", keyboardType = KeyboardType.Uri)
                        Spacer(Modifier.height(10.dp))
                        GcsTextField(uiState.portString, { viewModel.updatePort(it) }, "UDP port", placeholder = "14550", keyboardType = KeyboardType.Number)
                        Spacer(Modifier.height(10.dp))
                        Hint("Join the ESP32's Wi-Fi network on your phone first.")
                    }
                }
                AnimatedVisibility(visible = type == ConnectionType.BLUETOOTH) {
                    Column {
                        GcsTextField(uiState.bluetoothAddress, { viewModel.updateBluetoothAddress(it) }, "Paired device name or MAC", placeholder = "DroneControl-ESP32")
                        Spacer(Modifier.height(10.dp))
                        Hint("Pair the ESP32 in your phone's Bluetooth settings first. Original ESP32 only.")
                    }
                }
                AnimatedVisibility(visible = type == ConnectionType.SIMULATOR) {
                    Hint("A built-in simulated drone. Try every screen and control without hardware.")
                }

                Spacer(Modifier.height(8.dp))
                RowDivider()
                InfoRow("Status", UiStatus.linkStateName(state), statusColor = UiStatus.linkColor(state))
                Spacer(Modifier.height(8.dp))

                if (state == ConnectionState.DISCONNECTED) {
                    PrimaryButton("Connect", onClick = { viewModel.toggleConnect() }, height = 52.dp)
                } else {
                    TonalButton(
                        text = if (state == ConnectionState.CONNECTING) "Cancel" else "Disconnect",
                        onClick = { viewModel.toggleConnect() },
                        tint = colors.danger,
                        modifier = Modifier.fillMaxWidth(),
                        height = 52.dp
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Activity")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 16.dp)
                    .clip(GcsShapes.panel)
                    .background(colors.surfaceSunken)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (uiState.consoleLogs.isEmpty()) {
                    Text(
                        "Messages from the link and the flight controller appear here.",
                        style = GcsType.caption,
                        color = colors.textMuted,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(state = listState) {
                        items(uiState.consoleLogs) { line ->
                            val lineColor = when {
                                line.contains("ERR") || line.startsWith("[ALERT]") -> colors.danger
                                line.startsWith("[FC]") -> colors.textPrimary
                                line.startsWith("[ACK]") -> colors.success
                                line.startsWith("[TX]") -> colors.accent
                                else -> colors.textSecondary
                            }
                            Text(line, style = GcsType.console, color = lineColor, modifier = Modifier.padding(vertical = 1.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = GcsType.caption,
        color = GcsTheme.colors.textMuted,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}
