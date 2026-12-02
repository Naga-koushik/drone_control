package com.dronecontrol.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dronecontrol.ui.theme.GcsTheme
import com.dronecontrol.ui.theme.GcsType

/**
 * Press-and-hold direction pad. Each arm reports pressed / released; the centre button is a
 * single tap (hover / brake).
 */
@Composable
fun DirectionalButtonPad(
    title: String,
    upIcon: ImageVector,
    downIcon: ImageVector,
    leftIcon: ImageVector,
    rightIcon: ImageVector,
    onUpPressed: (Boolean) -> Unit,
    onDownPressed: (Boolean) -> Unit,
    onLeftPressed: (Boolean) -> Unit,
    onRightPressed: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    padSize: Dp = 200.dp,
    centerIcon: ImageVector? = null,
    centerLabel: String = "Hold",
    onCenterClick: () -> Unit = {},
    accentColor: Color = GcsTheme.colors.accent
) {
    val colors = GcsTheme.colors
    val buttonSize = padSize * 0.30f
    val inset = padSize * 0.035f

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(padSize)
                .clip(CircleShape)
                .background(colors.surface)
        ) {
            PadButton(upIcon, accentColor, buttonSize, onUpPressed, Modifier.align(Alignment.TopCenter).padding(top = inset))
            PadButton(downIcon, accentColor, buttonSize, onDownPressed, Modifier.align(Alignment.BottomCenter).padding(bottom = inset))
            PadButton(leftIcon, accentColor, buttonSize, onLeftPressed, Modifier.align(Alignment.CenterStart).padding(start = inset))
            PadButton(rightIcon, accentColor, buttonSize, onRightPressed, Modifier.align(Alignment.CenterEnd).padding(end = inset))

            // Centre: tap to hover in place
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(buttonSize * 0.95f)
                    .clip(CircleShape)
                    .background(colors.surfaceRaised)
                    .clickable(onClick = onCenterClick)
            ) {
                if (centerIcon != null) {
                    Icon(centerIcon, contentDescription = centerLabel, tint = colors.textPrimary, modifier = Modifier.size(buttonSize * 0.30f))
                }
                Text(centerLabel, style = GcsType.caption, color = colors.textSecondary, maxLines = 1)
            }
        }
        if (title.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(title, style = GcsType.label, color = colors.textMuted)
        }
    }
}

/**
 * One arm of the pad. Always reports release, even when the gesture is cancelled or the
 * button leaves composition while held: a stuck input would keep the drone moving.
 */
@Composable
private fun PadButton(
    icon: ImageVector,
    accent: Color,
    buttonSize: Dp,
    onStateChanged: (isPressed: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GcsTheme.colors
    var isPressed by remember { mutableStateOf(false) }
    val currentOnStateChanged by rememberUpdatedState(onStateChanged)
    val bg by animateColorAsState(if (isPressed) accent else colors.surfaceRaised, label = "padBg")
    val fg by animateColorAsState(if (isPressed) colors.onAccent else colors.textPrimary, label = "padFg")
    val scale by animateFloatAsState(if (isPressed) 0.94f else 1f, label = "padScale")

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(buttonSize)
            .scale(scale)
            .clip(RoundedCornerShape(buttonSize * 0.32f))
            .background(bg)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        currentOnStateChanged(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPressed = false
                            currentOnStateChanged(false)
                        }
                    }
                )
            }
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(buttonSize * 0.48f))
    }
}
