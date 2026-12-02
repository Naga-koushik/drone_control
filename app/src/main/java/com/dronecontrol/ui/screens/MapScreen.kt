package com.dronecontrol.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dronecontrol.ui.components.CircleIconButton
import com.dronecontrol.ui.components.GcsShapes
import com.dronecontrol.ui.components.ScreenHeader
import com.dronecontrol.ui.components.SimulationBadge
import com.dronecontrol.ui.components.StatusPill
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType
import com.dronecontrol.utils.Formatters
import com.dronecontrol.viewmodel.DroneUiState
import kotlin.math.cos
import kotlin.math.sin

data class TrailPoint(val lat: Double, val lon: Double)

/** View radius options in metres (distance from the centre to the outer ring). */
private val ZOOM_RADII_M = listOf(25, 50, 100, 200, 500, 1000, 2000)

/**
 * Top-down position view centred on home: drone arrow, heading, flight trail and
 * distance rings in real metres.
 */
@Composable
fun MapScreen(
    uiState: DroneUiState,
    modifier: Modifier = Modifier
) {
    val telemetry = uiState.telemetry
    val colors = GcsTheme.colors
    val measurer = rememberTextMeasurer()

    // Home = takeoff point reported by the drone; until known, centre on the drone.
    val homeLat = if (telemetry.hasHome) telemetry.homeLatitude else telemetry.latitude
    val homeLon = if (telemetry.hasHome) telemetry.homeLongitude else telemetry.longitude
    val hasPosition = telemetry.latitude != 0.0 || telemetry.longitude != 0.0 // 0,0 = no GPS position yet

    var zoomIndex by remember { mutableIntStateOf(2) } // 100 m
    val trail = remember { mutableStateListOf<TrailPoint>() }

    LaunchedEffect(telemetry.latitude, telemetry.longitude) {
        if (hasPosition && telemetry.isArmed && telemetry.relativeAltitude > 0.5f) {
            trail.add(TrailPoint(telemetry.latitude, telemetry.longitude))
            if (trail.size > 300) trail.removeAt(0)
        }
    }

    Column(modifier = modifier.fillMaxSize().background(colors.background)) {
        ScreenHeader(
            title = "Map",
            subtitle = if (telemetry.hasHome) "Centred on home" else "Centred on drone",
            trailing = { if (uiState.isSimulation) SimulationBadge() }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                .clip(GcsShapes.panel)
                .background(colors.surface)
        ) {
            val radiusM = ZOOM_RADII_M[zoomIndex]
            val ringLabelStyle = TextStyle(fontSize = 11.sp, color = colors.textMuted)

            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val outer = size.minDimension / 2f - 28.dp.toPx()
                val pxPerM = outer / radiusM

                // Distance rings with labels
                listOf(0.5f, 1f).forEach { f ->
                    val r = outer * f
                    drawCircle(colors.divider, r, c, style = Stroke(1.dp.toPx()))
                    // Label sits on the ring's upper-right diagonal, clear of the N marker and axes
                    val label = measurer.measure(Formatters.formatDistance(radiusM * f), ringLabelStyle)
                    val diag = r * 0.7071f
                    drawText(label, topLeft = Offset(c.x + diag + 4.dp.toPx(), c.y - diag - label.size.height))
                }
                val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))
                drawLine(colors.divider, Offset(c.x, c.y - outer), Offset(c.x, c.y + outer), 1.dp.toPx(), pathEffect = dash)
                drawLine(colors.divider, Offset(c.x - outer, c.y), Offset(c.x + outer, c.y), 1.dp.toPx(), pathEffect = dash)
                val north = measurer.measure("N", TextStyle(fontSize = 12.sp, color = colors.textSecondary))
                drawText(north, topLeft = Offset(c.x - north.size.width / 2f, c.y - outer - north.size.height - 4.dp.toPx()))

                if (!hasPosition) return@Canvas

                val mPerDegLat = 111_132.95
                val mPerDegLon = 111_132.95 * cos(Math.toRadians(homeLat))
                fun toScreen(lat: Double, lon: Double) = Offset(
                    (c.x + (lon - homeLon) * mPerDegLon * pxPerM).toFloat(),
                    (c.y - (lat - homeLat) * mPerDegLat * pxPerM).toFloat()
                )

                // Trail
                if (trail.size > 1) {
                    val path = Path()
                    trail.forEachIndexed { i, p ->
                        val s = toScreen(p.lat, p.lon)
                        if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y)
                    }
                    drawPath(path, colors.accent.copy(alpha = 0.55f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                // Home marker
                if (telemetry.hasHome) {
                    drawCircle(colors.accent.copy(alpha = 0.18f), 14.dp.toPx(), c)
                    drawCircle(colors.accent, 6.dp.toPx(), c)
                    drawCircle(colors.surface, 2.5.dp.toPx(), c)
                }

                // Drone: heading arrow (edge clamp keeps it visible when out of range)
                var d = toScreen(telemetry.latitude, telemetry.longitude)
                val maxR = size.minDimension / 2f - 12.dp.toPx()
                val v = d - c
                val dist = v.getDistance()
                if (dist > maxR) d = c + v * (maxR / dist)
                val hdg = Math.toRadians(telemetry.heading.toDouble())
                drawLine(
                    colors.accent.copy(alpha = 0.6f),
                    d,
                    Offset((d.x + 32.dp.toPx() * sin(hdg)).toFloat(), (d.y - 32.dp.toPx() * cos(hdg)).toFloat()),
                    2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                rotate(telemetry.heading, pivot = d) {
                    val arrow = Path().apply {
                        moveTo(d.x, d.y - 13.dp.toPx())
                        lineTo(d.x + 9.dp.toPx(), d.y + 10.dp.toPx())
                        lineTo(d.x, d.y + 5.dp.toPx())
                        lineTo(d.x - 9.dp.toPx(), d.y + 10.dp.toPx())
                        close()
                    }
                    drawPath(arrow, colors.textPrimary)
                    drawPath(arrow, colors.accent, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
                }
            }

            if (!hasPosition) {
                Text(
                    "Waiting for a GPS position",
                    style = GcsType.body,
                    color = colors.textMuted,
                    modifier = Modifier.align(Alignment.Center).padding(top = 80.dp)
                )
            }

            // Readouts
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    if (telemetry.hasHome) "${Formatters.formatDistance(telemetry.distanceToHome)} from home" else "Home not set",
                    colors.accent,
                    showDot = false
                )
                if (telemetry.isArmed) StatusPill("Armed", colors.danger)
            }
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill("${Formatters.formatHeading(telemetry.heading)} ${Formatters.getCardinalDirection(telemetry.heading)}", colors.textSecondary, showDot = false)
                StatusPill(Formatters.formatAltitude(telemetry.relativeAltitude), colors.textSecondary, showDot = false)
            }

            // Controls
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircleIconButton(Icons.Default.Add, "Zoom in", { zoomIndex = (zoomIndex - 1).coerceAtLeast(0) })
                CircleIconButton(Icons.Default.Remove, "Zoom out", { zoomIndex = (zoomIndex + 1).coerceAtMost(ZOOM_RADII_M.lastIndex) })
                CircleIconButton(Icons.Default.CenterFocusStrong, "Fit drone", {
                    val needed = telemetry.distanceToHome * 1.25f
                    zoomIndex = ZOOM_RADII_M.indexOfFirst { it >= needed }.let { if (it < 0) ZOOM_RADII_M.lastIndex else it }
                })
                CircleIconButton(Icons.Outlined.DeleteSweep, "Clear trail", { trail.clear() })
            }
        }
    }
}
