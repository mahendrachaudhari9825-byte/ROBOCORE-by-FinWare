package com.example.face

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.model.EyeStyle
import com.example.model.FacePreferences
import com.example.model.GazeDirection
import com.example.model.RobotExpression
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun RobotFaceCanvas(
    expression: RobotExpression,
    gazeDirection: GazeDirection,
    facePreferences: FacePreferences,
    isListening: Boolean,
    isSpeaking: Boolean,
    faceOffsetX: Float = 0f,
    faceOffsetY: Float = 0f,
    isLowPowerMode: Boolean = false,
    manualBlinkKey: Int = 0,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    touchBurstKey: Int = 0,
    modifier: Modifier = Modifier
) {
    val animationsActive = facePreferences.animationsEnabled && !isLowPowerMode
    val studio = LocalStudioColors.current

    // Natural variable-interval blinking (never mechanical or constant)
    var blinkTarget by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(manualBlinkKey) {
        if (manualBlinkKey > 0 && !facePreferences.eyesClosedManually) {
            blinkTarget = 0.04f
            delay((120L / facePreferences.blinkSpeedMultiplier.coerceIn(0.5f, 2.0f)).toLong().coerceIn(70L, 220L))
            blinkTarget = 1f
        }
    }
    LaunchedEffect(animationsActive, facePreferences.blinkSpeedMultiplier, facePreferences.eyesClosedManually, expression) {
        if (!animationsActive || facePreferences.eyesClosedManually || expression == RobotExpression.STANDBY) {
            blinkTarget = if (facePreferences.eyesClosedManually) 0f else 1f
            return@LaunchedEffect
        }
        val random = Random(System.currentTimeMillis())
        while (true) {
            val baseDelay = random.nextLong(2200L, 5800L)
            val scaledDelay = (baseDelay / facePreferences.blinkSpeedMultiplier.coerceIn(0.5f, 2.0f)).toLong()
            delay(scaledDelay.coerceAtLeast(900L))
            blinkTarget = 0.04f
            delay((120L / facePreferences.blinkSpeedMultiplier).toLong().coerceIn(70L, 220L))
            blinkTarget = 1f
            // Occasional natural double-blink
            if (random.nextFloat() < 0.16f) {
                delay(150L)
                blinkTarget = 0.06f
                delay(100L)
                blinkTarget = 1f
            }
        }
    }

    // Kinetic sparkle/pulse burst on head-pat, double-tap, or bump
    val burstProgress = remember { Animatable(0f) }
    LaunchedEffect(touchBurstKey) {
        if (touchBurstKey > 0 && animationsActive) {
            burstProgress.snapTo(0.01f)
            burstProgress.animateTo(1f, animationSpec = tween(550, easing = FastOutSlowInEasing))
            burstProgress.snapTo(0f)
        }
    }

    // Gentle variable idle gaze drift when neutral
    var idleGazeX by remember { mutableFloatStateOf(0f) }
    var idleGazeY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animationsActive, gazeDirection, expression) {
        if (!animationsActive || gazeDirection != GazeDirection.CENTER || expression == RobotExpression.STANDBY) {
            idleGazeX = 0f
            idleGazeY = 0f
            return@LaunchedEffect
        }
        val random = Random(System.currentTimeMillis() + 42)
        while (true) {
            delay(random.nextLong(2400L, 5200L))
            if (random.nextFloat() < 0.45f) {
                idleGazeX = 0f
                idleGazeY = 0f
            } else {
                idleGazeX = (random.nextFloat() * 2f - 1f) * 0.55f
                idleGazeY = (random.nextFloat() * 2f - 1f) * 0.30f
            }
        }
    }

    val blinkOpenness by animateFloatAsState(
        targetValue = when {
            facePreferences.eyesClosedManually -> 0.03f
            expression == RobotExpression.SLEEPY -> 0.34f * blinkTarget
            expression == RobotExpression.STANDBY -> 0.14f
            else -> blinkTarget
        },
        animationSpec = if (animationsActive) tween(110, easing = FastOutSlowInEasing) else tween(0),
        label = "blinkOpenness"
    )

    val parallaxX by animateFloatAsState(
        targetValue = tiltX.coerceIn(-1f, 1f),
        animationSpec = spring(stiffness = 180f),
        label = "parallaxX"
    )
    val parallaxY by animateFloatAsState(
        targetValue = tiltY.coerceIn(-1f, 1f),
        animationSpec = spring(stiffness = 180f),
        label = "parallaxY"
    )

    val targetGazeX = when (gazeDirection) {
        GazeDirection.LEFT -> -0.8f
        GazeDirection.RIGHT -> 0.8f
        GazeDirection.CENTER -> if (expression == RobotExpression.CURIOUS) 0.35f else idleGazeX + parallaxX * 0.25f
        else -> 0f
    }
    val targetGazeY = when (gazeDirection) {
        GazeDirection.UP -> -0.7f
        GazeDirection.DOWN -> 0.7f
        GazeDirection.CENTER -> if (expression == RobotExpression.CURIOUS) -0.25f else idleGazeY + parallaxY * 0.18f
        else -> 0f
    }

    val animatedGazeX by animateFloatAsState(
        targetValue = targetGazeX.coerceIn(-0.9f, 0.9f),
        animationSpec = spring(stiffness = 220f),
        label = "gazeX"
    )
    val animatedGazeY by animateFloatAsState(
        targetValue = targetGazeY.coerceIn(-0.85f, 0.85f),
        animationSpec = spring(stiffness = 220f),
        label = "gazeY"
    )

    val transition = rememberInfiniteTransition(label = "faceActivity")
    val pulsePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isSpeaking) 480 else 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulsePhase"
    )

    val resolvedEyeColor = remember(expression, facePreferences.eyeColorHex) {
        when (expression) {
            RobotExpression.ERROR -> StatusError
            RobotExpression.ALERT -> StatusWarning
            RobotExpression.OFFLINE -> Color(0xFF64748B)
            RobotExpression.SUCCESS -> StatusSuccess
            else -> Color(facePreferences.eyeColorHex)
        }
    }
    val secondaryGlow = remember(expression, studio.secondaryGlow, studio.tertiaryGlow) {
        when (expression) {
            RobotExpression.ERROR -> Color(0xFFFF6B6B)
            RobotExpression.ALERT -> Color(0xFFFFD166)
            RobotExpression.SUCCESS -> studio.primaryGlow
            else -> studio.secondaryGlow
        }
    }

    val intensity = facePreferences.expressionIntensity.coerceIn(0.4f, 1.4f)
    val leftPath = remember { Path() }
    val rightPath = remember { Path() }
    val burstValue = burstProgress.value

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("robot_face_canvas")
            .semantics {
                contentDescription = "ROBOCORE digital face showing ${expression.label} expression"
            }
    ) {
        val centerX = size.width * 0.5f + faceOffsetX + parallaxX * 14f
        val centerY = size.height * 0.45f + faceOffsetY + parallaxY * 10f
        val baseUnit = minOf(size.width * 0.25f, size.height * 0.50f) * facePreferences.eyeSizeScale
        val eyeWidth = baseUnit * 0.92f
        val baseEyeHeight = baseUnit * when (expression) {
            RobotExpression.SURPRISED -> 1.18f
            RobotExpression.LISTENING -> 1.08f
            RobotExpression.STANDBY -> 0.55f
            else -> 0.96f
        }
        val eyeSpacing = baseUnit * 1.48f * facePreferences.eyeSpacingScale

        // Ambient optical halo behind visor
        if (studio.chromaticGradientsEnabled) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        resolvedEyeColor.copy(alpha = 0.18f),
                        secondaryGlow.copy(alpha = 0.09f),
                        Color.Transparent
                    ),
                    center = Offset(centerX, centerY),
                    radius = baseUnit * 2.4f
                ),
                radius = baseUnit * 2.4f,
                center = Offset(centerX, centerY)
            )
        }

        // Listening subtle radial indicator
        if (isListening || expression == RobotExpression.LISTENING) {
            val ringRadius = baseUnit * (1.72f + (if (animationsActive) pulsePhase * 0.24f else 0.1f))
            drawCircle(
                brush = Brush.linearGradient(listOf(resolvedEyeColor.copy(alpha = 0.45f), secondaryGlow.copy(alpha = 0.45f))),
                radius = ringRadius,
                center = Offset(centerX, centerY),
                style = Stroke(width = 4f)
            )
        }

        // Kinetic touch / pat / surprise burst rings & sparkles
        if (burstValue > 0f && burstValue < 1f) {
            val fade = 1f - burstValue
            val burstRadius = baseUnit * (1.15f + burstValue * 1.35f)
            drawCircle(
                color = secondaryGlow.copy(alpha = 0.55f * fade),
                radius = burstRadius,
                center = Offset(centerX, centerY),
                style = Stroke(width = 5f * fade)
            )
            for (k in 0 until 8) {
                val angle = (k * (PI / 4.0)) + burstValue * 0.8
                val sx = centerX + (cos(angle) * burstRadius).toFloat()
                val sy = centerY + (sin(angle) * burstRadius * 0.72).toFloat()
                drawCircle(
                    color = resolvedEyeColor.copy(alpha = 0.85f * fade),
                    radius = 7f * fade,
                    center = Offset(sx, sy)
                )
            }
        }

        val leftScale = when (expression) {
            RobotExpression.CURIOUS -> 1.08f
            RobotExpression.CONFUSED -> 0.84f
            else -> 1f
        }
        val rightScale = when (expression) {
            RobotExpression.CURIOUS -> 0.92f
            RobotExpression.CONFUSED -> 1.12f
            else -> 1f
        }

        val effectiveGazeX = if (expression == RobotExpression.THINKING && animationsActive) {
            (pulsePhase * 2f - 1f) * 0.65f
        } else {
            animatedGazeX
        }

        val leftCenter = Offset(centerX - eyeSpacing * 0.5f, centerY)
        val rightCenter = Offset(centerX + eyeSpacing * 0.5f, centerY)

        drawSingleEye(
            center = leftCenter,
            width = eyeWidth * leftScale,
            height = (baseEyeHeight * leftScale * blinkOpenness).coerceAtLeast(6f),
            isLeft = true,
            style = facePreferences.eyeStyle,
            expression = expression,
            eyeColor = resolvedEyeColor,
            secondaryGlow = secondaryGlow,
            bezelHighlight = studio.bezelTopHighlight,
            bezelShadow = studio.bezelBottomShadow,
            gazeX = effectiveGazeX,
            gazeY = animatedGazeY,
            intensity = intensity,
            isClosed = blinkOpenness < 0.16f,
            pulse = if (animationsActive) pulsePhase else 0.5f,
            reusablePath = leftPath
        )

        drawSingleEye(
            center = rightCenter,
            width = eyeWidth * rightScale,
            height = (baseEyeHeight * rightScale * blinkOpenness).coerceAtLeast(6f),
            isLeft = false,
            style = facePreferences.eyeStyle,
            expression = expression,
            eyeColor = resolvedEyeColor,
            secondaryGlow = secondaryGlow,
            bezelHighlight = studio.bezelTopHighlight,
            bezelShadow = studio.bezelBottomShadow,
            gazeX = effectiveGazeX,
            gazeY = animatedGazeY,
            intensity = intensity,
            isClosed = blinkOpenness < 0.16f,
            pulse = if (animationsActive) pulsePhase else 0.5f,
            reusablePath = rightPath
        )

        // Vibrant speaking audio visualizer bars
        if (isSpeaking || expression == RobotExpression.SPEAKING) {
            val barCount = 9
            val barSpacing = baseUnit * 0.20f
            val voiceY = centerY + baseUnit * 0.88f
            for (i in 0 until barCount) {
                val offsetIndex = i - barCount / 2
                val wave = if (animationsActive) {
                    val angle = (pulsePhase * PI * 2.0) + (i * 0.78)
                    (0.35f + 0.65f * ((sin(angle).toFloat() + 1f) * 0.5f))
                } else {
                    0.5f
                }
                val centerWeight = 1f - (kotlin.math.abs(offsetIndex) / 5f) * 0.45f
                val barHeight = (baseUnit * 0.28f * wave * centerWeight).coerceAtLeast(7f)
                val bx = centerX + offsetIndex * barSpacing
                drawLine(
                    brush = Brush.verticalGradient(listOf(resolvedEyeColor, secondaryGlow)),
                    start = Offset(bx, voiceY - barHeight * 0.5f),
                    end = Offset(bx, voiceY + barHeight * 0.5f),
                    strokeWidth = 7f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun DrawScope.drawSingleEye(
    center: Offset,
    width: Float,
    height: Float,
    isLeft: Boolean,
    style: EyeStyle,
    expression: RobotExpression,
    eyeColor: Color,
    secondaryGlow: Color,
    bezelHighlight: Color,
    bezelShadow: Color,
    gazeX: Float,
    gazeY: Float,
    intensity: Float,
    isClosed: Boolean,
    pulse: Float,
    reusablePath: Path
) {
    if (isClosed) {
        drawLine(
            brush = Brush.horizontalGradient(listOf(eyeColor.copy(alpha = 0.75f), secondaryGlow.copy(alpha = 0.85f))),
            start = Offset(center.x - width * 0.44f, center.y),
            end = Offset(center.x + width * 0.44f, center.y),
            strokeWidth = (width * 0.085f).coerceAtLeast(4.5f),
            cap = StrokeCap.Round
        )
        return
    }

    val topLeft = Offset(center.x - width * 0.5f, center.y - height * 0.5f)
    val eyeSize = Size(width, height)

    // Happy / Success joyful chromatic arc eyes
    if ((expression == RobotExpression.HAPPY || expression == RobotExpression.SUCCESS) &&
        style != EyeStyle.FUTURISTIC_ROBOTIC
    ) {
        reusablePath.reset()
        val arcHeight = height * 0.35f * intensity
        reusablePath.moveTo(center.x - width * 0.44f, center.y + arcHeight * 0.3f)
        reusablePath.quadraticTo(
            center.x,
            center.y - arcHeight * 1.15f,
            center.x + width * 0.44f,
            center.y + arcHeight * 0.3f
        )
        drawPath(
            path = reusablePath,
            color = eyeColor.copy(alpha = 0.28f),
            style = Stroke(width = (width * 0.22f).coerceAtLeast(10f), cap = StrokeCap.Round)
        )
        drawPath(
            path = reusablePath,
            brush = Brush.horizontalGradient(listOf(eyeColor, secondaryGlow, eyeColor)),
            style = Stroke(width = (width * 0.14f).coerceAtLeast(6f), cap = StrokeCap.Round)
        )
        return
    }

    val cornerRadius = when (style) {
        EyeStyle.MINIMAL_GEOMETRIC -> CornerRadius(width * 0.20f, width * 0.20f)
        EyeStyle.SOFT_EXPRESSIVE -> CornerRadius(width * 0.46f, width * 0.46f)
        EyeStyle.FUTURISTIC_ROBOTIC -> CornerRadius(width * 0.14f, width * 0.14f)
    }
    val bezelRadius = CornerRadius(cornerRadius.x + 8f, cornerRadius.y + 8f)

    // Layer 1: Skeuomorphic outer optical glow + brushed chassis bezel socket
    drawRoundRect(
        color = eyeColor.copy(alpha = 0.16f),
        topLeft = Offset(topLeft.x - 10f, topLeft.y - 10f),
        size = Size(width + 20f, height + 20f),
        cornerRadius = bezelRadius
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(bezelHighlight, Color(0xFF1A243B), bezelShadow),
            start = topLeft,
            end = Offset(topLeft.x + width, topLeft.y + height)
        ),
        topLeft = Offset(topLeft.x - 5f, topLeft.y - 5f),
        size = Size(width + 10f, height + 10f),
        cornerRadius = bezelRadius
    )

    // Layer 2: Deep recessed optical cavity
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF0B152A), Color(0xFF04070F)),
            center = center,
            radius = maxOf(width, height) * 0.68f
        ),
        topLeft = topLeft,
        size = eyeSize,
        cornerRadius = cornerRadius
    )

    // Layer 3: Lens Core & Iris according to selected EyeStyle
    when (style) {
        EyeStyle.MINIMAL_GEOMETRIC -> {
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(eyeColor, secondaryGlow.copy(alpha = 0.88f)),
                    start = topLeft,
                    end = Offset(topLeft.x + width, topLeft.y + height)
                ),
                topLeft = Offset(topLeft.x + 3f, topLeft.y + 3f),
                size = Size((width - 6f).coerceAtLeast(4f), (height - 6f).coerceAtLeast(4f)),
                cornerRadius = cornerRadius
            )
            val pupilRadius = minOf(width, height) * when (expression) {
                RobotExpression.SURPRISED -> 0.14f
                RobotExpression.LISTENING -> 0.24f
                else -> 0.19f
            }
            val pupilOffset = Offset(
                center.x + gazeX * width * 0.18f,
                center.y + gazeY * height * 0.18f
            )
            drawCircle(
                color = Color(0xFF050A14),
                radius = pupilRadius,
                center = pupilOffset
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = pupilRadius * 0.28f,
                center = Offset(pupilOffset.x - pupilRadius * 0.34f, pupilOffset.y - pupilRadius * 0.34f)
            )
        }

        EyeStyle.SOFT_EXPRESSIVE -> {
            drawRoundRect(
                color = eyeColor.copy(alpha = 0.20f),
                topLeft = topLeft,
                size = eyeSize,
                cornerRadius = cornerRadius
            )
            drawRoundRect(
                brush = Brush.linearGradient(listOf(eyeColor, secondaryGlow)),
                topLeft = topLeft,
                size = eyeSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = (width * 0.065f).coerceAtLeast(3.5f))
            )
            val irisRadius = minOf(width, height) * when (expression) {
                RobotExpression.SURPRISED -> 0.24f
                RobotExpression.LISTENING -> 0.36f
                else -> 0.31f
            }
            val pupilPos = Offset(
                center.x + gazeX * width * 0.20f,
                center.y + gazeY * height * 0.20f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.92f), eyeColor, secondaryGlow.copy(alpha = 0.85f)),
                    center = Offset(pupilPos.x - irisRadius * 0.15f, pupilPos.y - irisRadius * 0.15f),
                    radius = irisRadius * 1.15f
                ),
                radius = irisRadius,
                center = pupilPos
            )
            drawCircle(
                color = Color(0xFF040914),
                radius = irisRadius * 0.42f,
                center = pupilPos
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.94f),
                radius = irisRadius * 0.24f,
                center = Offset(pupilPos.x - irisRadius * 0.34f, pupilPos.y - irisRadius * 0.34f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.55f),
                radius = irisRadius * 0.11f,
                center = Offset(pupilPos.x + irisRadius * 0.28f, pupilPos.y + irisRadius * 0.28f)
            )
        }

        EyeStyle.FUTURISTIC_ROBOTIC -> {
            drawRoundRect(
                brush = Brush.linearGradient(listOf(eyeColor.copy(alpha = 0.22f), secondaryGlow.copy(alpha = 0.12f))),
                topLeft = topLeft,
                size = eyeSize,
                cornerRadius = cornerRadius
            )
            drawRoundRect(
                brush = Brush.linearGradient(listOf(eyeColor, secondaryGlow)),
                topLeft = topLeft,
                size = eyeSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = (width * 0.055f).coerceAtLeast(3f))
            )
            val reticlePos = Offset(
                center.x + gazeX * width * 0.22f,
                center.y + gazeY * height * 0.20f
            )
            val reticleRadius = minOf(width, height) * 0.29f
            drawCircle(
                color = secondaryGlow.copy(alpha = 0.85f),
                radius = reticleRadius,
                center = reticlePos,
                style = Stroke(width = 3.5f)
            )
            drawCircle(
                color = eyeColor,
                radius = reticleRadius * (0.40f + 0.12f * pulse),
                center = reticlePos
            )
            drawLine(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, eyeColor.copy(alpha = 0.65f), Color.Transparent)),
                start = Offset(topLeft.x + 6f, reticlePos.y),
                end = Offset(topLeft.x + width - 6f, reticlePos.y),
                strokeWidth = 2.5f
            )
        }
    }

    // Layer 4: Curved specular glass highlight across top lens lip
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.24f), Color.Transparent),
            startY = topLeft.y,
            endY = topLeft.y + height * 0.42f
        ),
        topLeft = Offset(topLeft.x + width * 0.08f, topLeft.y + 3f),
        size = Size(width * 0.84f, (height * 0.36f).coerceAtLeast(4f)),
        cornerRadius = cornerRadius
    )

    // Expression overlays (eyebrows / diagnostic marks)
    when (expression) {
        RobotExpression.ERROR -> {
            val s = minOf(width, height) * 0.22f
            drawLine(Color.White, Offset(center.x - s, center.y - s), Offset(center.x + s, center.y + s), 5f, StrokeCap.Round)
            drawLine(Color.White, Offset(center.x + s, center.y - s), Offset(center.x - s, center.y + s), 5f, StrokeCap.Round)
        }

        RobotExpression.OFFLINE -> {
            drawLine(
                color = Color(0xFFCBD5E1),
                start = Offset(center.x - width * 0.3f, center.y + height * 0.3f),
                end = Offset(center.x + width * 0.3f, center.y - height * 0.3f),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
        }

        RobotExpression.ALERT -> {
            val innerY = center.y - height * 0.46f
            val outerY = center.y - height * 0.62f
            val startX = if (isLeft) center.x - width * 0.45f else center.x + width * 0.45f
            val endX = if (isLeft) center.x + width * 0.40f else center.x - width * 0.40f
            drawLine(eyeColor, Offset(startX, outerY), Offset(endX, innerY), 5f, StrokeCap.Round)
        }

        RobotExpression.THINKING -> {
            drawLine(
                color = Color(0xFF071018),
                start = Offset(topLeft.x, topLeft.y + height * 0.14f),
                end = Offset(topLeft.x + width, topLeft.y + height * 0.14f),
                strokeWidth = height * 0.22f
            )
        }

        RobotExpression.CONFUSED -> {
            val browY = if (isLeft) topLeft.y - 8f else topLeft.y - 18f
            drawLine(
                color = eyeColor,
                start = Offset(center.x - width * 0.38f, browY),
                end = Offset(center.x + width * 0.38f, browY + (if (isLeft) 8f else -8f)),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
        }

        RobotExpression.CURIOUS -> {
            if (isLeft) {
                drawArc(
                    color = eyeColor,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - width * 0.36f, topLeft.y - height * 0.24f),
                    size = Size(width * 0.72f, height * 0.26f),
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                )
            }
        }

        RobotExpression.SURPRISED -> {
            drawArc(
                color = eyeColor,
                startAngle = 205f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(center.x - width * 0.38f, topLeft.y - height * 0.28f),
                size = Size(width * 0.76f, height * 0.26f),
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
        }

        RobotExpression.HAPPY, RobotExpression.SUCCESS -> {
            if (style == EyeStyle.FUTURISTIC_ROBOTIC) {
                val r = minOf(width, height) * 0.26f
                drawArc(
                    color = Color.White,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
            }
        }

        else -> Unit
    }
}
