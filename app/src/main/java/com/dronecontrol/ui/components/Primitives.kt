package com.dronecontrol.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType

/** Corner radii used across the app. */
object GcsShapes {
    val panel = RoundedCornerShape(24.dp)
    val inner = RoundedCornerShape(16.dp)
    val control = RoundedCornerShape(14.dp)
    val pill = RoundedCornerShape(50)
}

/** A content group: tonal surface, generous padding, no border. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: Dp = 20.dp,
    color: Color = GcsTheme.colors.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(GcsShapes.panel)
            .background(color)
            .padding(padding),
        content = content
    )
}

/** Small heading above a group of content. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable (RowScope.() -> Unit)? = null) {
    val colors = GcsTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = text, style = GcsType.section, color = colors.textMuted, modifier = Modifier.weight(1f))
        trailing?.invoke(this)
    }
}

@Composable
fun StatusDot(color: Color, size: Dp = 8.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
    )
}

/** Soft tinted pill with an optional status dot. */
@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = true,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .clip(GcsShapes.pill)
            .background(color.copy(alpha = if (GcsTheme.colors.isDark) 0.16f else 0.12f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        } else if (showDot) {
            StatusDot(color, 7.dp)
            Spacer(Modifier.width(7.dp))
        }
        Text(text = text, style = GcsType.label, color = color, maxLines = 1)
    }
}

/** Big number with a small unit and a caption underneath. */
@Composable
fun Metric(
    label: String,
    value: String,
    unit: String = "",
    modifier: Modifier = Modifier,
    valueColor: Color = GcsTheme.colors.textPrimary,
    large: Boolean = false
) {
    val colors = GcsTheme.colors
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = value, style = if (large) GcsType.metricLarge else GcsType.metric, color = valueColor, maxLines = 1)
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = GcsType.metricUnit,
                    color = colors.textMuted,
                    modifier = Modifier.padding(bottom = if (large) 5.dp else 3.dp)
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(text = label, style = GcsType.caption, color = colors.textMuted, maxLines = 1)
    }
}

/** Label / value row for lists inside a [Panel]. */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = GcsTheme.colors.textPrimary,
    icon: ImageVector? = null,
    statusColor: Color? = null
) {
    val colors = GcsTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
        }
        Text(text = label, style = GcsType.body, color = colors.textSecondary, modifier = Modifier.weight(1f))
        if (statusColor != null) {
            StatusDot(statusColor, 7.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text = value, style = GcsType.numeric, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RowDivider(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(
        modifier = modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(1.dp)
            .background(GcsTheme.colors.divider)
    )
}

data class SegmentOption(val label: String, val icon: ImageVector? = null)

/** iOS-style segmented control: sunken track with a raised sliding thumb. */
@Composable
fun SegmentedControl(
    options: List<SegmentOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GcsTheme.colors
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(GcsShapes.control)
            .background(colors.surfaceSunken)
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val thumbOffset by animateDpAsState(segmentWidth * selectedIndex.coerceAtLeast(0), tween(220), label = "segment")
        if (selectedIndex >= 0) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (colors.isDark) colors.surfaceRaised else colors.surface)
            )
        }
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { index, option ->
                val selected = index == selectedIndex
                val tint by animateColorAsState(if (selected) colors.textPrimary else colors.textMuted, label = "segTint")
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onSelect(index) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (option.icon != null) {
                        Icon(option.icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(option.label, style = GcsType.label, color = tint, maxLines = 1)
                }
            }
        }
    }
}

/** Large filled pill button. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    container: Color = GcsTheme.colors.accent,
    content: Color = GcsTheme.colors.onAccent,
    height: Dp = 56.dp
) {
    val colors = GcsTheme.colors
    val bg = if (enabled) container else colors.surfaceRaised
    val fg = if (enabled) content else colors.textMuted
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(GcsShapes.control)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = GcsType.bodyMedium, color = fg)
    }
}

/** Tonal (secondary) button. */
@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    tint: Color = GcsTheme.colors.textPrimary,
    height: Dp = 48.dp
) {
    val colors = GcsTheme.colors
    val fg = if (enabled) tint else colors.textMuted
    Row(
        modifier = modifier
            .height(height)
            .clip(GcsShapes.control)
            .background(colors.surfaceRaised)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = GcsType.label, color = fg, maxLines = 1)
    }
}

/** Round icon button on a tonal background. */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    background: Color = GcsTheme.colors.surfaceRaised,
    tint: Color = GcsTheme.colors.textPrimary
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.46f))
    }
}

/** Filled text field without the Material underline. */
@Composable
fun GcsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val colors = GcsTheme.colors
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = GcsType.caption) },
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, color = colors.textMuted) }) else null,
        singleLine = true,
        textStyle = GcsType.body.copy(color = colors.textPrimary),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = GcsShapes.control,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceRaised,
            unfocusedContainerColor = colors.surfaceRaised,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedLabelColor = colors.accent,
            unfocusedLabelColor = colors.textMuted,
            cursorColor = colors.accent,
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary
        ),
        modifier = modifier.fillMaxWidth()
    )
}

/** Large screen title with optional subtitle and trailing content. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null
) {
    val colors = GcsTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (subtitle != null) {
                Text(subtitle, style = GcsType.label, color = colors.textMuted)
                Spacer(Modifier.height(2.dp))
            }
            Text(title, style = GcsType.title, color = colors.textPrimary)
        }
        trailing?.invoke(this)
    }
}

/** Small "Simulator" marker shown whenever data is simulated. */
@Composable
fun SimulationBadge(modifier: Modifier = Modifier) {
    StatusPill(text = "Simulator", color = GcsTheme.colors.warning, modifier = modifier)
}
