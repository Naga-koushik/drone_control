package com.dronecontrol.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dronecontrol.data.ConnectionState
import com.dronecontrol.ui.components.ArmConfirmationDialog
import com.dronecontrol.ui.components.ArtificialHorizon
import com.dronecontrol.ui.components.CircleIconButton
import com.dronecontrol.ui.components.CompassRose
import com.dronecontrol.ui.components.DirectionalButtonPad
import com.dronecontrol.ui.components.FlightActionBar
import com.dronecontrol.ui.components.GcsShapes
import com.dronecontrol.ui.components.Metric
import com.dronecontrol.ui.components.ModeSelectorDialog
import com.dronecontrol.ui.components.SimulationBadge
import com.dronecontrol.ui.components.StatusPill
import com.dronecontrol.ui.components.TakeoffAltitudeDialog
import com.dronecontrol.ui.components.UiStatus
import com.dronecontrol.ui.components.friendlyName
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType
import com.dronecontrol.utils.Formatters
import com.dronecontrol.viewmodel.DroneUiState
import com.dronecontrol.viewmodel.DroneViewModel
import java.util.Locale

/**
 * Full-screen landscape flight cockpit:
 *   left pad = climb / descend / turn, centre = readouts + instruments + commands, right pad = move.
 */
@Composable
fun FlightCockpitScreen(
    uiState: DroneUiState,
    viewModel: DroneViewModel,
    onCloseCockpit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetry = uiState.telemetry
    val colors = GcsTheme.colors
    val state = uiState.connectionState
    val canCommand = state.canSendCommands

    LandscapeImmersive()
    BackHandler(onBack = onCloseCockpit)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // ---------------------------------------------------------------- top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircleIconButton(Icons.Default.Close, "Close flight controls", onCloseCockpit, size = 40.dp)
            Spacer(Modifier.width(4.dp))
            Text(
                UiStatus.vehicleHeadline(state, telemetry),
                style = GcsType.headline,
                color = when {
                    state == ConnectionState.ERROR -> colors.danger
                    telemetry.isArmed -> colors.success
                    else -> colors.textPrimary
                }
            )
            Spacer(Modifier.width(4.dp))
            StatusPill(
                text = if (canCommand) telemetry.flightMode.friendlyName else "Mode",
                color = if (canCommand) colors.accent else colors.textMuted,
                icon = Icons.Outlined.Tune,
                onClick = if (canCommand) ({ viewModel.openModeSelector() }) else null
            )
            Spacer(Modifier.weight(1f))
            if (uiState.isSimulation) SimulationBadge()
            StatusPill(UiStatus.linkStateName(state), UiStatus.linkColor(state))
            StatusPill(
                text = Formatters.formatBattery(telemetry.batteryPercentage),
                color = UiStatus.batteryColor(telemetry.batteryPercentage)
            )
        }

        Spacer(Modifier.height(10.dp))

        // ---------------------------------------------------------------- main area
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PadSlot(Modifier.weight(1f)) { padSize ->
                DirectionalButtonPad(
                    title = "Climb · Turn",
                    upIcon = Icons.Default.KeyboardDoubleArrowUp,
                    downIcon = Icons.Default.KeyboardDoubleArrowDown,
                    leftIcon = Icons.AutoMirrored.Filled.RotateLeft,
                    rightIcon = Icons.AutoMirrored.Filled.RotateRight,
                    padSize = padSize,
                    centerIcon = Icons.Default.PanTool,
                    centerLabel = "Hold",
                    onUpPressed = { viewModel.setClimb(it) },
                    onDownPressed = { viewModel.setDescend(it) },
                    onLeftPressed = { viewModel.setTurnLeft(it) },
                    onRightPressed = { viewModel.setTurnRight(it) },
                    onCenterClick = { viewModel.emergencyBrake() }
                )
            }

            // Centre column
            Column(
                modifier = Modifier.weight(1.35f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(GcsShapes.inner)
                        .background(colors.surface)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Metric("Altitude", String.format(Locale.US, "%.1f", telemetry.relativeAltitude), "m", Modifier.weight(1f))
                    Metric("Speed", String.format(Locale.US, "%.1f", telemetry.groundSpeed), "m/s", Modifier.weight(1f))
                    Metric("Climb", String.format(Locale.US, "%+.1f", telemetry.verticalSpeed), "m/s", Modifier.weight(1f))
                    Metric("Home", Formatters.formatDistance(telemetry.distanceToHome).removeSuffix(" m").removeSuffix(" km"),
                        if (telemetry.distanceToHome >= 1000f) "km" else "m", Modifier.weight(1f))
                }

                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val gauge = minOf(maxHeight, (maxWidth - 16.dp) / 2).coerceAtMost(170.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        ArtificialHorizon(roll = telemetry.roll, pitch = telemetry.pitch, size = gauge)
                        CompassRose(heading = telemetry.heading, size = gauge)
                    }
                }

                FlightActionBar(
                    isArmed = telemetry.isArmed,
                    enabled = canCommand,
                    onArmClick = { viewModel.toggleArm() },
                    onTakeoffClick = { viewModel.openTakeoffDialog() },
                    onLandClick = { viewModel.land() },
                    onRtlClick = { viewModel.returnToLaunch() },
                    onHoldClick = { viewModel.hold() },
                    height = 62.dp
                )
            }

            PadSlot(Modifier.weight(1f)) { padSize ->
                DirectionalButtonPad(
                    title = "Move",
                    upIcon = Icons.Default.KeyboardArrowUp,
                    downIcon = Icons.Default.KeyboardArrowDown,
                    leftIcon = Icons.Default.KeyboardArrowLeft,
                    rightIcon = Icons.Default.KeyboardArrowRight,
                    padSize = padSize,
                    centerIcon = Icons.Default.PanTool,
                    centerLabel = "Hold",
                    onUpPressed = { viewModel.setMoveForward(it) },
                    onDownPressed = { viewModel.setMoveBackward(it) },
                    onLeftPressed = { viewModel.setMoveLeft(it) },
                    onRightPressed = { viewModel.setMoveRight(it) },
                    onCenterClick = { viewModel.emergencyBrake() }
                )
            }
        }
    }

    if (uiState.isArmConfirmDialogOpen) {
        ArmConfirmationDialog(onConfirm = { viewModel.confirmArm() }, onDismiss = { viewModel.dismissArmDialog() })
    }
    if (uiState.isTakeoffDialogOpen) {
        TakeoffAltitudeDialog(
            initialAltitude = uiState.targetTakeoffAlt,
            onConfirm = { alt -> viewModel.confirmTakeoff(alt) },
            onDismiss = { viewModel.dismissTakeoffDialog() }
        )
    }
    if (uiState.isModeSelectorOpen) {
        ModeSelectorDialog(
            currentMode = telemetry.flightMode,
            onSelectMode = { mode -> viewModel.selectFlightMode(mode) },
            onDismiss = { viewModel.dismissModeSelector() }
        )
    }
}

/** Centres a pad and sizes it to the space available (leaves room for its caption). */
@Composable
private fun PadSlot(modifier: Modifier, content: @Composable (Dp) -> Unit) {
    BoxWithConstraints(modifier = modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth - 12.dp, maxHeight - 32.dp).coerceIn(120.dp, 240.dp)
        Box(contentAlignment = Alignment.Center) { content(size) }
    }
}

/** Lock to landscape and hide system bars while the cockpit is shown; restore on exit. */
@Composable
private fun LandscapeImmersive() {
    val activity = LocalContext.current as? Activity
    val view = LocalView.current
    DisposableEffect(Unit) {
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = previous
        }
    }
}
