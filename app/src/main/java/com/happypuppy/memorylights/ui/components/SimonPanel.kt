package com.happypuppy.memorylights.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.happypuppy.memorylights.R
import com.happypuppy.memorylights.domain.enums.ColorBlindShape
import com.happypuppy.memorylights.domain.enums.SimonButton
import com.happypuppy.memorylights.ui.theme.LocalReducedMotion
import com.happypuppy.memorylights.ui.theme.MyApplicationTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SimonPanel(
    color: Color,
    colorName: String,
    isLit: Boolean = false,
    userPressed: Boolean = false,
    /** When non-null, draws a high-contrast geometric marker for color-blind mode (#35). */
    colorBlindShape: ColorBlindShape? = null,
    modifier: Modifier = Modifier,
    onTouchStateChanged: (Boolean) -> Unit = {}
) {
    // Palette tones derived from the pad's base color
    val highlightColor = remember(color) { lerp(color, Color.White, 0.14f) }
    val shadowColor = remember(color) {
        Color(
            red = color.red * 0.80f,
            green = color.green * 0.80f,
            blue = color.blue * 0.80f,
            alpha = 1f
        )
    }
    val brightHighlight = remember(color) { lerp(color, Color.White, 0.48f) }
    val brightColor = remember(color) { lerp(color, Color.White, 0.34f) }
    val brightDimColor = remember(color) { lerp(color, Color.White, 0.22f) }
    val ledCoreColor = remember(color) { lerp(color, Color.White, 0.72f) }
    val darkBorderColor = remember(color) {
        Color(
            red = color.red * 0.22f,
            green = color.green * 0.22f,
            blue = color.blue * 0.22f,
            alpha = 0.95f
        )
    }
    val innerShadowColor = remember(color) {
        Color(
            red = color.red * 0.14f,
            green = color.green * 0.14f,
            blue = color.blue * 0.14f,
            alpha = 0.95f
        )
    }

    val reducedMotion = LocalReducedMotion.current
    val density = LocalDensity.current
    val maxPressDepthPx = with(density) { 3.5.dp.toPx() }
    val currentOnTouchStateChanged by rememberUpdatedState(onTouchStateChanged)

    var lastTouchOffset by remember { mutableStateOf<Offset?>(null) }
    var tapWaveTrigger by remember { mutableIntStateOf(0) }

    // Physical 3D plunge spring on press/release
    val pressAnimation by animateFloatAsState(
        targetValue = if (userPressed) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.62f,
                stiffness = 700f
            )
        },
        label = "pressAnimation"
    )

    // Asymmetric backlit LED bloom: instant luminous punch (45 ms), smooth phosphor decay (190 ms)
    val isIlluminated = isLit || userPressed
    val glowAnim = remember { Animatable(if (isIlluminated) 1f else 0f) }
    LaunchedEffect(isIlluminated, reducedMotion) {
        if (reducedMotion) {
            glowAnim.snapTo(if (isIlluminated) 1f else 0f)
        } else if (isIlluminated) {
            glowAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 45, easing = FastOutSlowInEasing)
            )
        } else {
            glowAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
            )
        }
    }

    // Expanding light ring + micro-sparks anchored at the tap point
    val tapWaveAnim = remember { Animatable(1f) }
    LaunchedEffect(tapWaveTrigger, reducedMotion) {
        if (tapWaveTrigger == 0 || reducedMotion) {
            tapWaveAnim.snapTo(1f)
            return@LaunchedEffect
        }
        tapWaveAnim.snapTo(0f)
        tapWaveAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
        )
    }

    val glowValue = glowAnim.value
    val tapWaveProgress = tapWaveAnim.value

    // Accessibility content & state descriptions (localized)
    val buttonContentDesc = stringResource(R.string.a11y_simon_button, colorName)
    val stateDesc = stringResource(
        when {
            userPressed -> R.string.a11y_button_state_pressed
            isLit -> R.string.a11y_button_state_illuminated
            else -> R.string.a11y_button_state_off
        }
    )

    val outerShape = MaterialTheme.shapes.large
    val capShape = MaterialTheme.shapes.medium

    // Recessed housing frame + touch capture on semantic root so edge taps hit reliably
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(outerShape)
            .background(darkBorderColor)
            .border(
                width = 1.5.dp,
                color = color.copy(alpha = (0.14f + 0.45f * glowValue).coerceIn(0f, 1f)),
                shape = outerShape
            )
            .semantics {
                contentDescription = buttonContentDesc
                stateDescription = stateDesc
                role = Role.Button
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        lastTouchOffset = offset
                        tapWaveTrigger++
                        currentOnTouchStateChanged(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            // Always release even if gesture is cancelled or dragged off
                            currentOnTouchStateChanged(false)
                        }
                    }
                )
            }
    ) {
        // Movable 3D pad cap seated above a 5.dp bottom bevel that compresses on press
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 5.dp)
                .graphicsLayer {
                    val scale = 1f - 0.035f * pressAnimation
                    scaleX = scale
                    scaleY = scale
                    translationY = pressAnimation * maxPressDepthPx
                }
                .clip(capShape)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padCenter = Offset(size.width / 2f, size.height / 2f)

                // 1. Base sculptural diagonal lens gradient lerped by glowValue
                val topStop = lerp(highlightColor, brightHighlight, glowValue)
                val midStop = lerp(color, brightColor, glowValue)
                val botStop = lerp(shadowColor, brightDimColor, glowValue)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(topStop, midStop, botStop),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )

                // 2. Internal radial LED bulb bloom (biased toward finger while pressed)
                if (glowValue > 0.01f) {
                    val touchTarget = lastTouchOffset
                    val bloomCenter = if (userPressed && touchTarget != null) {
                        Offset(
                            x = padCenter.x + (touchTarget.x - padCenter.x) * 0.30f,
                            y = padCenter.y + (touchTarget.y - padCenter.y) * 0.30f
                        )
                    } else {
                        padCenter
                    }
                    val bloomRadius = maxOf(size.width, size.height) * 0.72f
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to ledCoreColor.copy(alpha = 0.85f * glowValue),
                                0.42f to brightColor.copy(alpha = 0.45f * glowValue),
                                1.0f to Color.Transparent
                            ),
                            center = bloomCenter,
                            radius = bloomRadius
                        )
                    )
                }

                // 3. Subtle glossy glass-dome sheen near top edge
                val sheenAlpha = (0.22f - 0.10f * pressAnimation + 0.12f * glowValue).coerceIn(0f, 0.40f)
                if (sheenAlpha > 0.01f) {
                    val insetX = 8.dp.toPx()
                    val insetTop = 5.dp.toPx()
                    val sheenHeight = (size.height * 0.24f).coerceAtLeast(10.dp.toPx())
                    val sheenCorner = 12.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = sheenAlpha),
                                Color.Transparent
                            ),
                            startY = insetTop,
                            endY = insetTop + sheenHeight
                        ),
                        topLeft = Offset(insetX, insetTop),
                        size = Size(
                            width = (size.width - insetX * 2f).coerceAtLeast(0f),
                            height = sheenHeight
                        ),
                        cornerRadius = CornerRadius(sheenCorner, sheenCorner)
                    )
                }

                // 4. Crisp inner bevel strokes (recessed shadow when pressed + luminous rim when lit)
                val strokeInset = 3.dp.toPx()
                val cornerPx = 14.dp.toPx()
                if (pressAnimation > 0.01f) {
                    val shadowAlpha = pressAnimation * 0.70f
                    val strokePx = 2.dp.toPx()
                    drawLine(
                        color = innerShadowColor.copy(alpha = shadowAlpha),
                        start = Offset(cornerPx, strokeInset),
                        end = Offset((size.width - cornerPx).coerceAtLeast(cornerPx), strokeInset),
                        strokeWidth = strokePx
                    )
                    drawLine(
                        color = innerShadowColor.copy(alpha = shadowAlpha),
                        start = Offset(strokeInset, cornerPx),
                        end = Offset(strokeInset, (size.height - cornerPx).coerceAtLeast(cornerPx)),
                        strokeWidth = strokePx
                    )
                }
                if (glowValue > 0.01f) {
                    val rimInset = 1.5.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.55f * glowValue),
                        topLeft = Offset(rimInset, rimInset),
                        size = Size(
                            width = (size.width - rimInset * 2f).coerceAtLeast(0f),
                            height = (size.height - rimInset * 2f).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                // 5. Touch light-ring + 6 radial micro-sparks
                if (!reducedMotion && tapWaveProgress < 0.99f) {
                    val waveOrigin = lastTouchOffset ?: padCenter
                    val minR = 10.dp.toPx()
                    val maxR = maxOf(size.width, size.height) * 0.65f
                    val ringRadius = minR + (maxR - minR) * tapWaveProgress
                    val ringFade = (1f - tapWaveProgress)
                    val ringStroke = (4.dp.toPx() * (1f - tapWaveProgress * 0.85f)).coerceAtLeast(0.5.dp.toPx())
                    drawCircle(
                        color = Color.White.copy(alpha = 0.65f * ringFade),
                        radius = ringRadius,
                        center = waveOrigin,
                        style = Stroke(width = ringStroke)
                    )

                    val sparkBaseAngleRad = (tapWaveTrigger % 6) * (10.0 * PI / 180.0)
                    val sparkTravelStart = 8.dp.toPx()
                    val sparkTravelSpan = maxR * 0.82f
                    val sparkRadius = (2.8.dp.toPx() * (1f - tapWaveProgress * 0.6f)).coerceAtLeast(1.dp.toPx())
                    for (k in 0 until 6) {
                        val angle = sparkBaseAngleRad + k * (PI / 3.0)
                        val dist = sparkTravelStart + sparkTravelSpan * tapWaveProgress
                        val sparkPos = Offset(
                            x = waveOrigin.x + (cos(angle) * dist).toFloat(),
                            y = waveOrigin.y + (sin(angle) * dist).toFloat()
                        )
                        drawCircle(
                            color = ledCoreColor.copy(alpha = 0.85f * ringFade),
                            radius = sparkRadius,
                            center = sparkPos
                        )
                    }
                }

                // 6. Color-blind marker (#35) drawn last so it always remains legible
                if (colorBlindShape != null) {
                    val halfSize = minOf(size.width, size.height) * 0.22f
                    drawColorBlindShape(
                        shape = colorBlindShape,
                        center = padCenter,
                        halfSize = halfSize
                    )
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SimonPanelPreview() {
    MyApplicationTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SimonPanel(
                        color = SimonButton.GREEN.color,
                        colorName = stringResource(SimonButton.GREEN.displayNameRes),
                        modifier = Modifier.size(120.dp)
                    )
                    SimonPanel(
                        color = SimonButton.RED.color,
                        colorName = stringResource(SimonButton.RED.displayNameRes),
                        isLit = true,
                        modifier = Modifier.size(120.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SimonPanel(
                        color = SimonButton.YELLOW.color,
                        colorName = stringResource(SimonButton.YELLOW.displayNameRes),
                        userPressed = true,
                        modifier = Modifier.size(120.dp)
                    )
                    SimonPanel(
                        color = SimonButton.BLUE.color,
                        colorName = stringResource(SimonButton.BLUE.displayNameRes),
                        isLit = true,
                        colorBlindShape = ColorBlindShape.CROSS,
                        modifier = Modifier.size(120.dp)
                    )
                }
            }
        }
    }
}
