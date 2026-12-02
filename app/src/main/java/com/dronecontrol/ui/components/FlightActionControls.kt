package com.dronecontrol.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dronecontrol.data.FlightMode
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Flight command bar: one prominent ARM / DISARM button and equal tiles for the rest.
 */
@Composable
fun FlightActionBar(
    isArmed: Boolean,
    enabled: Boolean,
    onArmClick: () -> Unit,
    onTakeoffClick: () -> Unit,
    onLandClick: () -> Unit,
    onRtlClick: () -> Unit,
    onHoldClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp
) {
    val colors = GcsTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ActionTile(
            label = if (isArmed) "Disarm" else "Arm",
            icon = if (isArmed) Icons.Default.Lock else Icons.Default.LockOpen,
            enabled = enabled,
            onClick = onArmClick,
            container = if (isArmed) colors.danger else colors.success,
            content = if (colors.isDark) Color(0xFF0B0C10) else Color.White,
            modifier = Modifier.weight(1.3f)
        )
        ActionTile("Takeoff", Icons.Default.FlightTakeoff, enabled, onTakeoffClick, modifier = Modifier.weight(1f))
        ActionTile("Hold", Icons.Default.PanTool, enabled, onHoldClick, modifier = Modifier.weight(1f))
        ActionTile("Land", Icons.Default.FlightLand, enabled, onLandClick, modifier = Modifier.weight(1f))
        ActionTile("Home", Icons.Default.Home, enabled, onRtlClick, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ActionTile(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = GcsTheme.colors.surfaceRaised,
    content: Color = GcsTheme.colors.textPrimary
) {
    val colors = GcsTheme.colors
    val bg = if (enabled) container else colors.surfaceRaised.copy(alpha = 0.5f)
    val fg = if (enabled) content else colors.textMuted
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clip(GcsShapes.control)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = GcsType.label, color = fg, maxLines = 1)
    }
}

/** Shared dialog shell: rounded surface, icon, title, body, actions. */
@Composable
fun GcsDialog(
    title: String,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = GcsTheme.colors.accent,
    content: @Composable () -> Unit,
    actions: @Composable () -> Unit
) {
    val colors = GcsTheme.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(GcsShapes.panel)
                .background(colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            if (icon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(iconTint.copy(alpha = 0.15f))
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(16.dp))
            }
            Text(title, style = GcsType.headline.copy(fontSize = 20.sp, lineHeight = 26.sp), color = colors.textPrimary)
            Spacer(Modifier.height(10.dp))
            content()
            Spacer(Modifier.height(24.dp))
            actions()
        }
    }
}

@Composable
fun ArmConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = GcsTheme.colors
    GcsDialog(
        title = "Arm the motors?",
        onDismiss = onDismiss,
        icon = Icons.Default.Warning,
        iconTint = colors.danger,
        content = {
            Text(
                "The propellers will start spinning. Make sure nobody is near the drone and the area is clear.",
                style = GcsType.body,
                color = colors.textSecondary
            )
        },
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TonalButton("Cancel", onDismiss, modifier = Modifier.weight(1f), height = 52.dp)
                PrimaryButton(
                    "Arm",
                    onConfirm,
                    modifier = Modifier.weight(1f),
                    container = colors.danger,
                    content = Color.White,
                    height = 52.dp
                )
            }
        }
    )
}

@Composable
fun TakeoffAltitudeDialog(
    initialAltitude: Double = 10.0,
    onConfirm: (altitude: Double) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = GcsTheme.colors
    var altitude by remember { mutableFloatStateOf(initialAltitude.toFloat().coerceIn(2f, 50f)) }
    GcsDialog(
        title = "Take off",
        onDismiss = onDismiss,
        icon = Icons.Default.FlightTakeoff,
        content = {
            Text(
                "The drone arms, climbs to this height and holds there. Needs a GPS lock.",
                style = GcsType.body,
                color = colors.textSecondary
            )
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                Text(
                    String.format(Locale.US, "%d", altitude.roundToInt()),
                    style = GcsType.display,
                    color = colors.textPrimary
                )
                Text(" m", style = GcsType.headline, color = colors.textMuted, modifier = Modifier.padding(bottom = 4.dp))
            }
            Slider(
                value = altitude,
                onValueChange = { altitude = it },
                valueRange = 2f..50f,
                steps = 47,
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.surfaceRaised,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent
                )
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("2 m", style = GcsType.caption, color = colors.textMuted, modifier = Modifier.weight(1f))
                Text("50 m", style = GcsType.caption, color = colors.textMuted)
            }
        },
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TonalButton("Cancel", onDismiss, modifier = Modifier.weight(1f), height = 52.dp)
                PrimaryButton("Take off", { onConfirm(altitude.roundToInt().toDouble()) }, modifier = Modifier.weight(1f), height = 52.dp)
            }
        }
    )
}

/** Flight mode picker. */
@Composable
fun ModeSelectorDialog(
    currentMode: FlightMode,
    onSelectMode: (FlightMode) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = GcsTheme.colors
    GcsDialog(
        title = "Flight mode",
        onDismiss = onDismiss,
        content = {
            Text(
                "The direction pad flies the drone in Alt hold, Hold and Pos hold.",
                style = GcsType.caption,
                color = colors.textMuted
            )
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .clip(GcsShapes.inner)
                    .background(colors.surfaceRaised)
            ) {
                FlightMode.selectable.forEachIndexed { index, mode ->
                    val selected = mode == currentMode
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mode.friendlyName, style = GcsType.bodyMedium, color = if (selected) colors.accent else colors.textPrimary)
                            Text(mode.description, style = GcsType.caption, color = colors.textMuted)
                        }
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = "Current", tint = colors.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                    if (index < FlightMode.selectable.lastIndex) RowDivider(inset = 16.dp)
                }
            }
        },
        actions = {
            TonalButton("Close", onDismiss, modifier = Modifier.fillMaxWidth(), height = 50.dp)
        }
    )
}

/** Human-friendly mode name ("Alt hold" instead of "ALT HOLD"). */
val FlightMode.friendlyName: String
    get() = when (this) {
        FlightMode.MANUAL -> "Manual"
        FlightMode.STABILIZE -> "Stabilize"
        FlightMode.ALT_HOLD -> "Alt hold"
        FlightMode.POS_HOLD -> "Pos hold"
        FlightMode.HOLD -> "Hold"
        FlightMode.AUTO -> "Auto"
        FlightMode.GUIDED -> "Guided"
        FlightMode.RTL -> "Return home"
        FlightMode.LAND -> "Land"
        FlightMode.OTHER -> "Other"
    }
