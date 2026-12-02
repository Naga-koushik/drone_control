package com.dronecontrol.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.HorizonGroundBottom
import com.dronecontrol.ui.theme.HorizonGroundTop
import com.dronecontrol.ui.theme.HorizonSkyBottom
import com.dronecontrol.ui.theme.HorizonSkyTop
import com.dronecontrol.ui.theme.InstrumentYellow
import kotlin.math.cos
import kotlin.math.sin

/**
 * Attitude indicator. The horizon rotates with roll and shifts with pitch;
 * the aircraft symbol and roll pointer are fixed.
 */
@Composable
fun ArtificialHorizon(
    roll: Float,
    pitch: Float,
    modifier: Modifier = Modifier,
    size: Dp = 150.dp
) {
    val colors = GcsTheme.colors
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        // 40 degrees of pitch span the gauge radius
        val pxPerDeg = r / 40f
        val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }

        clipPath(circle) {
            rotate(degrees = -roll, pivot = c) {
                val horizonY = c.y + pitch.coerceIn(-60f, 60f) * pxPerDeg
                drawRect(
                    brush = Brush.verticalGradient(listOf(HorizonSkyTop, HorizonSkyBottom), startY = horizonY - r * 2, endY = horizonY),
                    topLeft = Offset(c.x - r * 2, horizonY - r * 3),
                    size = Size(r * 4, r * 3)
                )
                drawRect(
                    brush = Brush.verticalGradient(listOf(HorizonGroundTop, HorizonGroundBottom), startY = horizonY, endY = horizonY + r * 2),
                    topLeft = Offset(c.x - r * 2, horizonY),
                    size = Size(r * 4, r * 3)
                )
                drawLine(Color.White, Offset(c.x - r * 2, horizonY), Offset(c.x + r * 2, horizonY), strokeWidth = 1.5.dp.toPx())

                // Pitch ladder every 10 degrees, short marks at 5
                for (deg in -30..30 step 5) {
                    if (deg == 0) continue
                    val y = horizonY - deg * pxPerDeg
                    val half = if (deg % 10 == 0) r * 0.28f else r * 0.14f
                    drawLine(
                        Color.White.copy(alpha = 0.85f),
                        Offset(c.x - half, y), Offset(c.x + half, y),
                        strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round
                    )
                }
            }
        }

        // Roll scale (fixed) with ticks at 0, 10, 20, 30, 45, 60 degrees
        val tickOuter = r - 3.dp.toPx()
        listOf(-60, -45, -30, -20, -10, 0, 10, 20, 30, 45, 60).forEach { a ->
            val rad = Math.toRadians(a.toDouble() - 90.0)
            val len = if (a % 30 == 0) 9.dp.toPx() else 5.dp.toPx()
            drawLine(
                Color.White.copy(alpha = 0.9f),
                Offset(c.x + (tickOuter * cos(rad)).toFloat(), c.y + (tickOuter * sin(rad)).toFloat()),
                Offset(c.x + ((tickOuter - len) * cos(rad)).toFloat(), c.y + ((tickOuter - len) * sin(rad)).toFloat()),
                strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round
            )
        }
        // Roll pointer (rotates with roll, points at the scale)
        rotate(degrees = -roll, pivot = c) {
            val tipY = c.y - tickOuter + 11.dp.toPx()
            val pointer = Path().apply {
                moveTo(c.x, tipY)
                lineTo(c.x - 6.dp.toPx(), tipY + 9.dp.toPx())
                lineTo(c.x + 6.dp.toPx(), tipY + 9.dp.toPx())
                close()
            }
            drawPath(pointer, InstrumentYellow)
        }

        // Fixed aircraft symbol
        val w = r * 0.42f
        val stroke = 3.5.dp.toPx()
        drawLine(InstrumentYellow, Offset(c.x - w, c.y), Offset(c.x - w * 0.35f, c.y), stroke, StrokeCap.Round)
        drawLine(InstrumentYellow, Offset(c.x - w * 0.35f, c.y), Offset(c.x - w * 0.35f, c.y + 7.dp.toPx()), stroke, StrokeCap.Round)
        drawLine(InstrumentYellow, Offset(c.x + w * 0.35f, c.y), Offset(c.x + w, c.y), stroke, StrokeCap.Round)
        drawLine(InstrumentYellow, Offset(c.x + w * 0.35f, c.y), Offset(c.x + w * 0.35f, c.y + 7.dp.toPx()), stroke, StrokeCap.Round)
        drawCircle(InstrumentYellow, 3.5.dp.toPx(), c)

        // Bezel
        drawCircle(colors.surfaceRaised, r - 1.dp.toPx(), c, style = Stroke(2.dp.toPx()))
    }
}

/**
 * Heading indicator: the compass card rotates so the current heading is under the fixed
 * marker at the top.
 */
@Composable
fun CompassRose(
    heading: Float,
    modifier: Modifier = Modifier,
    size: Dp = 150.dp
) {
    val colors = GcsTheme.colors
    val measurer = rememberTextMeasurer()
    val cardinalStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
    val northStyle = cardinalStyle.copy(color = colors.danger)
    val minorStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, color = colors.textMuted)

    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(colors.surfaceSunken, r, c)

        rotate(degrees = -heading, pivot = c) {
            for (deg in 0 until 360 step 10) {
                val rad = Math.toRadians(deg.toDouble() - 90.0)
                val major = deg % 30 == 0
                val outer = r - 4.dp.toPx()
                val len = if (major) 9.dp.toPx() else 5.dp.toPx()
                drawLine(
                    if (major) colors.textSecondary else colors.textMuted.copy(alpha = 0.6f),
                    Offset(c.x + (outer * cos(rad)).toFloat(), c.y + (outer * sin(rad)).toFloat()),
                    Offset(c.x + ((outer - len) * cos(rad)).toFloat(), c.y + ((outer - len) * sin(rad)).toFloat()),
                    strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            val labels = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W", 30 to "3", 60 to "6", 120 to "12", 150 to "15", 210 to "21", 240 to "24", 300 to "30", 330 to "33")
            labels.forEach { (deg, text) ->
                val style = when {
                    deg == 0 -> northStyle
                    deg % 90 == 0 -> cardinalStyle
                    else -> minorStyle
                }
                val layout = measurer.measure(text, style)
                val rad = Math.toRadians(deg.toDouble() - 90.0)
                val labelR = r - 24.dp.toPx()
                val p = Offset(c.x + (labelR * cos(rad)).toFloat(), c.y + (labelR * sin(rad)).toFloat())
                // Keep letters upright relative to the card
                rotate(degrees = deg.toFloat(), pivot = p) {
                    drawText(layout, topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f))
                }
            }
        }

        // Fixed heading marker and drone symbol
        // Lubber line: a small triangle just inside the rim, pointing at the heading
        val marker = Path().apply {
            moveTo(c.x, c.y - r + 14.dp.toPx())
            lineTo(c.x - 6.dp.toPx(), c.y - r + 3.dp.toPx())
            lineTo(c.x + 6.dp.toPx(), c.y - r + 3.dp.toPx())
            close()
        }
        drawPath(marker, colors.accent)
        val body = Path().apply {
            moveTo(c.x, c.y - 12.dp.toPx())
            lineTo(c.x + 8.dp.toPx(), c.y + 9.dp.toPx())
            lineTo(c.x, c.y + 4.dp.toPx())
            lineTo(c.x - 8.dp.toPx(), c.y + 9.dp.toPx())
            close()
        }
        drawPath(body, colors.accent)
    }
}
