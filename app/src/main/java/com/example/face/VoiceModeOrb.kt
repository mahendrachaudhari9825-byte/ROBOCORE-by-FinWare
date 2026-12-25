package com.example.face

import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Distinct live motion and color energy states for [VoiceModeOrb].
 */
enum class VoiceOrbState(val label: String) {
    IDLE("Idle"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking")
}

// Official Google-inspired luminous voice palette
private val OrbBlue = Color(0xFF4285F4)
private val OrbRed = Color(0xFFEA4335)
private val OrbYellow = Color(0xFFFBBC05)
private val OrbGreen = Color(0xFF34A853)

/**
 * Target kinetic parameters per [VoiceOrbState].
 * Values are smoothly damped with frame-rate-independent exponential interpolation.
 */
@Immutable
private data class OrbDynamics(
    val speed: Float,
    val swirl: Float,
    val breathAmp: Float,
    val energy: Float,
    val ringSpin: Float,
    val coreBright: Float,
    val glowRadius: Float,
    val huePhaseShift: Float
)

private fun targetDynamics(state: VoiceOrbState): OrbDynamics = when (state) {
    VoiceOrbState.IDLE -> OrbDynamics(
        speed = 0.55f,
        swirl = 0.78f,
        breathAmp = 0.022f,
        energy = 0.72f,
        ringSpin = 0.25f,
        coreBright = 0.68f,
        glowRadius = 0.55f,
        huePhaseShift = 0.0f
    )
    VoiceOrbState.LISTENING -> OrbDynamics(
        speed = 1.15f,
        swirl = 1.15f,
        breathAmp = 0.048f,
        energy = 1.05f,
        ringSpin = 0.70f,
        coreBright = 0.92f,
        glowRadius = 0.85f,
        huePhaseShift = 0.55f
    )
    VoiceOrbState.THINKING -> OrbDynamics(
        speed = 1.85f,
        swirl = 1.62f,
        breathAmp = 0.032f,
        energy = 1.15f,
        ringSpin = 2.35f,
        coreBright = 1.0f,
        glowRadius = 0.90f,
        huePhaseShift = 1.45f
    )
    VoiceOrbState.SPEAKING -> OrbDynamics(
        speed = 1.48f,
        swirl = 1.38f,
        breathAmp = 0.068f,
        energy = 1.28f,
        ringSpin = 1.05f,
        coreBright = 1.08f,
        glowRadius = 1.0f,
        huePhaseShift = 2.25f
    )
}

/**
 * Pure GPU-side AGSL fragment shader (API 33+ / Android 13+).
 * Renders volumetric domain-warped fBM plasma clouds blending Google Blue, Red, Yellow, and Green
 * inside a silky anti-aliased sphere with internal subsurface glow, Fresnel glass rim sheen,
 * and soft exterior bloom — all in a SINGLE fragment pass on pure black (#000000).
 */
private const val VOICE_ORB_AGSL_SHADER = """
uniform float2 uResolution;
uniform float uTime;
uniform float uAudio;
uniform float uSwirl;
uniform float uEnergy;
uniform float uCoreBright;
uniform float uGlowRadius;
uniform float uRingSpin;
uniform float uPhaseShift;
uniform float uBreathScale;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float2x2 rot(float a) {
    float s = sin(a);
    float c = cos(a);
    return float2x2(c, -s, s, c);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.52;
    float2x2 m = float2x2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = m * p * 2.04 + float2(1.7, 9.2);
        a *= 0.50;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float minDim = min(uResolution.x, uResolution.y);
    float2 uv = (fragCoord - 0.5 * uResolution) / (minDim * 0.5);
    float dist = length(uv);

    // Core orb radius reserves outer margin for silky ambient aura bloom
    float orbRadius = (0.64 + uAudio * 0.055) * uBreathScale;

    // Color palette (linear-friendly vivid Google hues)
    float3 cBlue   = float3(0.2588, 0.5216, 0.9569); // #4285F4
    float3 cRed    = float3(0.9176, 0.2627, 0.2078); // #EA4335
    float3 cYellow = float3(0.9843, 0.7373, 0.0196); // #FBBC05
    float3 cGreen  = float3(0.2039, 0.6588, 0.3255); // #34A853

    // Gentle exterior atmospheric bloom on pure black
    float haloDist = max(dist - orbRadius, 0.0);
    float auraAngle = atan(uv.y, uv.x) + uTime * 0.35 + uPhaseShift;
    float3 auraTint = mix(
        mix(cBlue, cRed, 0.5 + 0.5 * sin(auraAngle)),
        mix(cGreen, cYellow, 0.5 + 0.5 * cos(auraAngle * 1.15 - 0.8)),
        0.5 + 0.5 * sin(auraAngle * 0.7 + 1.2)
    );
    float outerHalo = exp(-haloDist * (5.8 - uGlowRadius * 1.8)) * (0.34 + uAudio * 0.30 + uEnergy * 0.14);

    // Early out far outside bloom
    if (dist > 1.02) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    // Normalized spherical coordinates inside the orb
    float r = clamp(dist / orbRadius, 0.0, 1.0);
    float z = sqrt(max(1.0 - r * r, 0.0));
    float2 sphereUv = uv / max(orbRadius, 0.001);

    // Subtle lensing warp for luminous glass-orb depth
    float2 lensUv = sphereUv * (1.0 + 0.22 * r * r);
    lensUv = rot(uTime * 0.14 * (0.6 + uRingSpin * 0.35)) * lensUv;

    // Two-stage domain-warped fluid plasma clouds
    float t = uTime * 0.42;
    float2 q = float2(
        fbm(lensUv * 1.35 + float2(0.0, t * 0.65)),
        fbm(lensUv * 1.35 + float2(4.2, -t * 0.55))
    );
    float2 rWarp = float2(
        fbm(lensUv * 1.55 + uSwirl * 1.65 * q + float2(1.7, 9.2) + float2(t * 0.42, -t * 0.28)),
        fbm(lensUv * 1.55 + uSwirl * 1.65 * q + float2(8.3, 2.8) + float2(-t * 0.36, t * 0.46))
    );
    float f = fbm(lensUv * 1.65 + (1.45 + uAudio * 0.65) * rWarp);

    // Orbiting harmonic ink-cloud centers for distinct Google-color ribbons
    float a0 = uTime * 0.62 + uPhaseShift;
    float2 pBlue   = float2(cos(a0),            sin(a0 * 0.9)) * 0.44 + (q - 0.5) * 0.58;
    float2 pRed    = float2(cos(a0 + 1.57),     sin(a0 * 1.05 + 1.65)) * 0.42 + (rWarp - 0.5) * 0.54;
    float2 pYellow = float2(cos(a0 + 3.14),     sin(a0 * 0.85 + 3.05)) * 0.40 - (q - 0.5) * 0.52;
    float2 pGreen  = float2(cos(a0 + 4.71),     sin(a0 * 1.12 + 4.60)) * 0.43 - (rWarp - 0.5) * 0.56;

    float wBlue   = exp(-dot(sphereUv - pBlue,   sphereUv - pBlue)   * 2.2) + smoothstep(0.15, 0.85, q.x) * 0.45;
    float wRed    = exp(-dot(sphereUv - pRed,    sphereUv - pRed)    * 2.35) + smoothstep(0.25, 0.90, rWarp.x) * 0.42;
    float wYellow = exp(-dot(sphereUv - pYellow, sphereUv - pYellow) * 2.55) + smoothstep(0.28, 0.92, f) * 0.38;
    float wGreen  = exp(-dot(sphereUv - pGreen,  sphereUv - pGreen)  * 2.30) + smoothstep(0.20, 0.88, q.y) * 0.42;

    float wSum = wBlue + wRed + wYellow + wGreen + 0.001;
    float3 cloudCol = (cBlue * wBlue + cRed * wRed + cYellow * wYellow + cGreen * wGreen) / wSum;

    // Volumetric deep glass interior with luminous silky caustics
    float3 deepBase = float3(0.025, 0.035, 0.075);
    float caustic = pow(clamp(f * 1.18 + length(rWarp - 0.5) * 0.55, 0.0, 1.0), 1.45);
    float ribbonHighlight = smoothstep(0.46, 0.88, f) * (0.55 + uAudio * 0.45);

    float3 insideCol = mix(deepBase, cloudCol * (1.12 + uEnergy * 0.25), 0.38 + caustic * 0.62);
    // Warm luminous heart
    float coreMask = exp(-r * r * (2.6 - uAudio * 0.65));
    insideCol += mix(cloudCol, float3(0.95, 0.97, 1.0), 0.48) * coreMask * (0.28 + uCoreBright * 0.24 + uAudio * 0.28);
    // Silk caustic threads
    insideCol += mix(cloudCol, float3(1.0), 0.62) * ribbonHighlight * 0.26 * (0.5 + 0.5 * z);

    // Subtle iridescent Fresnel glass rim sheen
    float fresnel = pow(1.0 - z, 2.75);
    float rimAngle = atan(uv.y, uv.x) + uTime * (0.55 + uRingSpin * 0.6) + uPhaseShift;
    float3 rimColor = mix(
        mix(cBlue, cYellow, 0.5 + 0.5 * sin(rimAngle * 2.0)),
        mix(cRed, cGreen, 0.5 + 0.5 * cos(rimAngle * 2.0 + 0.9)),
        0.5 + 0.5 * sin(rimAngle + 0.6)
    );
    insideCol += rimColor * fresnel * (0.72 + uAudio * 0.48);

    // Soft top-left specular glass reflection for real spherical depth
    float2 specPos = float2(-0.30, -0.34);
    float spec = exp(-dot(sphereUv - specPos, sphereUv - specPos) * 8.5);
    insideCol += float3(0.95, 0.97, 1.0) * spec * 0.20;

    // Gentle filmic shoulder to prevent blown-out white clipping
    insideCol = insideCol / (float3(1.0) + insideCol * 0.22);

    // Crisp anti-aliased circular edge mask
    float edgeFeather = max(0.016, 2.5 / minDim);
    float orbMask = 1.0 - smoothstep(orbRadius - edgeFeather, orbRadius + edgeFeather * 0.85, dist);

    // Compose exterior atmospheric halo + orb over pure black
    float3 haloCol = auraTint * outerHalo;
    float3 finalCol = mix(haloCol, insideCol, orbMask);
    float outAlpha = clamp(orbMask + outerHalo * (1.0 - orbMask), 0.0, 1.0);

    // Premultiplied alpha for Compose drawRect
    return half4(finalCol * outAlpha, outAlpha);
}
"""

/**
 * Circular, live-animated Voice Mode Orb component using Google-inspired colors
 * (`#4285F4`, `#EA4335`, `#FBBC05`, `#34A853`) on pure black (`#000000`).
 *
 * Performance design:
 * - On Android 13+ (API 33+), runs a single-pass GPU AGSL [RuntimeShader] fragment shader
 *   with domain-warped fBM plasma, glass Fresnel rim, specular highlight, and ambient bloom.
 * - On Android 7–12 (API 24–32, e.g., Redmi 7A), falls back to a GPU-layered fluid Compose [Canvas]
 *   with additive orbiting plasma lobes and caustic waves — zero expensive offscreen blur layers.
 * - Animation runs inside `withFrameNanos` updating draw-phase primitive state (`mutableFloatStateOf`)
 *   so there are **zero Compose recompositions per frame** and smooth delta-time exponential damping.
 * - Automatically respects system reduced motion (`ANIMATOR_DURATION_SCALE == 0f`).
 */
@Composable
fun VoiceModeOrb(
    state: VoiceOrbState,
    audioLevel: Float = 0f,
    size: Dp = 260.dp,
    modifier: Modifier = Modifier,
    reducedMotionOverride: Boolean? = null
) {
    val context = LocalContext.current
    val reducedMotion = remember(context, reducedMotionOverride) {
        reducedMotionOverride ?: run {
            try {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) == 0f
            } catch (_: Exception) {
                false
            }
        }
    }

    // Primitive state read ONLY in draw scope -> zero recompositions per frame!
    val timeState = remember { mutableFloatStateOf(0f) }
    val audioState = remember { mutableFloatStateOf(0f) }
    val swirlState = remember { mutableFloatStateOf(targetDynamics(state).swirl) }
    val energyState = remember { mutableFloatStateOf(targetDynamics(state).energy) }
    val coreBrightState = remember { mutableFloatStateOf(targetDynamics(state).coreBright) }
    val glowRadiusState = remember { mutableFloatStateOf(targetDynamics(state).glowRadius) }
    val ringSpinState = remember { mutableFloatStateOf(targetDynamics(state).ringSpin) }
    val phaseShiftState = remember { mutableFloatStateOf(targetDynamics(state).huePhaseShift) }
    val breathScaleState = remember { mutableFloatStateOf(1f) }
    val lastFrameNanos = remember { mutableLongStateOf(0L) }

    // Latest target values captured without restarting the frame loop
    val targetAudio = audioLevel.coerceIn(0f, 1f)
    val targetDyn = targetDynamics(state)

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            // Calm static-breathing state respecting prefers-reduced-motion
            timeState.floatValue = 1.25f
            breathScaleState.floatValue = 1f
            return@LaunchedEffect
        }
        lastFrameNanos.longValue = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val prev = lastFrameNanos.longValue
                lastFrameNanos.longValue = frameNanos
                // Clamp delta-time so background resume never snaps the simulation
                val dt = if (prev == 0L) 1f / 60f else ((frameNanos - prev) / 1_000_000_000f).coerceIn(0.001f, 0.05f)

                val dampFast = 1f - exp(-9.5f * dt)
                val dampMed = 1f - exp(-4.2f * dt)
                val dampSlow = 1f - exp(-2.8f * dt)

                val curAudio = audioState.floatValue + (targetAudio - audioState.floatValue) * dampFast
                audioState.floatValue = curAudio

                val curSwirl = swirlState.floatValue + (targetDyn.swirl - swirlState.floatValue) * dampMed
                val curEnergy = energyState.floatValue + (targetDyn.energy - energyState.floatValue) * dampMed
                val curCore = coreBrightState.floatValue + (targetDyn.coreBright - coreBrightState.floatValue) * dampMed
                val curGlow = glowRadiusState.floatValue + (targetDyn.glowRadius - glowRadiusState.floatValue) * dampMed
                val curSpin = ringSpinState.floatValue + (targetDyn.ringSpin - ringSpinState.floatValue) * dampMed
                val curPhase = phaseShiftState.floatValue + (targetDyn.huePhaseShift - phaseShiftState.floatValue) * dampSlow

                swirlState.floatValue = curSwirl
                energyState.floatValue = curEnergy
                coreBrightState.floatValue = curCore
                glowRadiusState.floatValue = curGlow
                ringSpinState.floatValue = curSpin
                phaseShiftState.floatValue = curPhase

                // Speed scales seamlessly with current damped state + live voice audio reactivity
                val effectiveSpeed = targetDyn.speed * (0.85f + curAudio * 0.85f)
                val nextTime = (timeState.floatValue + dt * effectiveSpeed) % 628.3185f
                timeState.floatValue = nextTime

                val breath = 1f + sin(nextTime * 1.9f) * targetDyn.breathAmp +
                    sin(nextTime * 3.7f) * (targetDyn.breathAmp * 0.3f) +
                    curAudio * 0.045f
                breathScaleState.floatValue = breath
            }
        }
    }

    val a11yDescription = when (state) {
        VoiceOrbState.IDLE -> "ROBOCORE voice orb idle"
        VoiceOrbState.LISTENING -> "ROBOCORE voice orb listening"
        VoiceOrbState.THINKING -> "ROBOCORE voice orb thinking"
        VoiceOrbState.SPEAKING -> "ROBOCORE voice orb speaking"
    }

    Box(
        modifier = modifier
            .size(size)
            .testTag("voice_mode_orb")
            .semantics { contentDescription = a11yDescription },
        contentAlignment = Alignment.Center
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GpuShaderOrbCanvas(
                timeState = { timeState.floatValue },
                audioState = { audioState.floatValue },
                swirlState = { swirlState.floatValue },
                energyState = { energyState.floatValue },
                coreBrightState = { coreBrightState.floatValue },
                glowRadiusState = { glowRadiusState.floatValue },
                ringSpinState = { ringSpinState.floatValue },
                phaseShiftState = { phaseShiftState.floatValue },
                breathScaleState = { breathScaleState.floatValue },
                modifier = Modifier.size(size)
            )
        } else {
            FluidPlasmaFallbackOrbCanvas(
                timeState = { timeState.floatValue },
                audioState = { audioState.floatValue },
                swirlState = { swirlState.floatValue },
                energyState = { energyState.floatValue },
                coreBrightState = { coreBrightState.floatValue },
                glowRadiusState = { glowRadiusState.floatValue },
                ringSpinState = { ringSpinState.floatValue },
                phaseShiftState = { phaseShiftState.floatValue },
                breathScaleState = { breathScaleState.floatValue },
                modifier = Modifier.size(size)
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun GpuShaderOrbCanvas(
    timeState: () -> Float,
    audioState: () -> Float,
    swirlState: () -> Float,
    energyState: () -> Float,
    coreBrightState: () -> Float,
    glowRadiusState: () -> Float,
    ringSpinState: () -> Float,
    phaseShiftState: () -> Float,
    breathScaleState: () -> Float,
    modifier: Modifier = Modifier
) {
    val shader = remember { RuntimeShader(VOICE_ORB_AGSL_SHADER) }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }

    Box(
        modifier = modifier.drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            onDrawBehind {
                shader.setFloatUniform("uResolution", w, h)
                shader.setFloatUniform("uTime", timeState())
                shader.setFloatUniform("uAudio", audioState())
                shader.setFloatUniform("uSwirl", swirlState())
                shader.setFloatUniform("uEnergy", energyState())
                shader.setFloatUniform("uCoreBright", coreBrightState())
                shader.setFloatUniform("uGlowRadius", glowRadiusState())
                shader.setFloatUniform("uRingSpin", ringSpinState())
                shader.setFloatUniform("uPhaseShift", phaseShiftState())
                shader.setFloatUniform("uBreathScale", breathScaleState())
                drawRect(brush = shaderBrush)
            }
        }
    )
}

/**
 * Hardware-accelerated fluid plasma fallback for API 24–32 (including Android 10 Redmi 7A).
 * Uses layered orbiting radial gradient clouds + caustic ribbons + glass Fresnel rim + ambient halo.
 */
@Composable
private fun FluidPlasmaFallbackOrbCanvas(
    timeState: () -> Float,
    audioState: () -> Float,
    swirlState: () -> Float,
    energyState: () -> Float,
    coreBrightState: () -> Float,
    glowRadiusState: () -> Float,
    ringSpinState: () -> Float,
    phaseShiftState: () -> Float,
    breathScaleState: () -> Float,
    modifier: Modifier = Modifier
) {
    val clipPath = remember { Path() }
    val wavePath = remember { Path() }

    Canvas(modifier = modifier) {
        val t = timeState()
        val audio = audioState()
        val swirl = swirlState()
        val energy = energyState()
        val coreBright = coreBrightState()
        val glow = glowRadiusState()
        val spin = ringSpinState()
        val phase = phaseShiftState()
        val breath = breathScaleState()

        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val center = Offset(cx, cy)
        val minDim = minOf(size.width, size.height)
        val orbR = minDim * (0.32f + audio * 0.028f) * breath

        // 1. Soft exterior multi-hue bloom on pure black
        val auraR = orbR * (1.42f + glow * 0.20f)
        val aAngle = t * 0.55f + phase
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    OrbBlue.copy(alpha = (0.32f + audio * 0.20f).coerceIn(0f, 0.65f)),
                    OrbRed.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = Offset(cx + cos(aAngle) * orbR * 0.16f, cy + sin(aAngle) * orbR * 0.16f),
                radius = auraR
            ),
            radius = auraR,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    OrbGreen.copy(alpha = (0.24f + audio * 0.16f).coerceIn(0f, 0.55f)),
                    OrbYellow.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(cx - cos(aAngle * 0.9f) * orbR * 0.18f, cy - sin(aAngle * 1.1f) * orbR * 0.18f),
                radius = auraR * 0.96f
            ),
            radius = auraR * 0.96f,
            center = center
        )

        // 2. Cleanly clipped volumetric plasma sphere
        clipPath.reset()
        clipPath.addOval(
            androidx.compose.ui.geometry.Rect(
                left = cx - orbR,
                top = cy - orbR,
                right = cx + orbR,
                bottom = cy + orbR
            )
        )
        clipPath(clipPath) {
            // Deep obsidian glass interior
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0E1730), Color(0xFF050812), Color(0xFF010206)),
                    center = center,
                    radius = orbR
                ),
                radius = orbR,
                center = center
            )

            // 6 orbiting soft cloud lobes blended smoothly via Screen / Plus
            val baseAngle = t * (0.65f + spin * 0.25f) + phase
            val orbitAmp = orbR * (0.28f + swirl * 0.12f)
            drawPlasmaLobe(
                cx + cos(baseAngle) * orbitAmp,
                cy + sin(baseAngle * 0.92f) * orbitAmp * 0.88f,
                orbR * (0.86f + 0.08f * sin(t * 1.4f)),
                OrbBlue,
                (0.76f * energy).coerceIn(0.45f, 0.95f)
            )
            drawPlasmaLobe(
                cx + cos(baseAngle + 1.58f) * orbitAmp * 1.05f,
                cy + sin(baseAngle * 1.12f + 1.6f) * orbitAmp * 0.90f,
                orbR * (0.80f + 0.10f * cos(t * 1.7f)),
                OrbRed,
                (0.72f * energy).coerceIn(0.42f, 0.92f)
            )
            drawPlasmaLobe(
                cx + cos(baseAngle + 3.15f) * orbitAmp * 0.96f,
                cy + sin(baseAngle * 0.88f + 3.1f) * orbitAmp * 1.02f,
                orbR * (0.78f + 0.09f * sin(t * 2.1f + 1f)),
                OrbYellow,
                (0.68f * energy).coerceIn(0.38f, 0.88f)
            )
            drawPlasmaLobe(
                cx + cos(baseAngle + 4.72f) * orbitAmp,
                cy + sin(baseAngle * 1.08f + 4.6f) * orbitAmp * 0.92f,
                orbR * (0.84f + 0.08f * cos(t * 1.3f + 2f)),
                OrbGreen,
                (0.74f * energy).coerceIn(0.42f, 0.92f)
            )
            // Secondary counter-rotating ribbon lobes for rich liquid depth
            drawPlasmaLobe(
                cx - cos(baseAngle * 0.72f + 0.6f) * orbitAmp * 0.62f,
                cy + sin(baseAngle * 1.35f + 0.9f) * orbitAmp * 0.58f,
                orbR * 0.66f,
                OrbBlue.copy(red = 0.40f, green = 0.68f, blue = 1f),
                0.42f + audio * 0.25f
            )
            drawPlasmaLobe(
                cx + sin(baseAngle * 0.85f + 2.2f) * orbitAmp * 0.56f,
                cy - cos(baseAngle * 1.25f + 1.4f) * orbitAmp * 0.62f,
                orbR * 0.62f,
                OrbYellow.copy(red = 1f, green = 0.86f, blue = 0.35f),
                0.35f + audio * 0.20f
            )

            // Subtle silk caustic waves crossing inside the sphere
            val waveCount = 3
            for (wIdx in 0 until waveCount) {
                wavePath.reset()
                val amp = orbR * (0.11f + audio * 0.09f + wIdx * 0.03f)
                val freq = 2.6f + wIdx * 0.9f
                val wPhase = t * (1.25f + wIdx * 0.35f) + wIdx * 1.8f + phase
                val steps = 28
                for (s in 0..steps) {
                    val u = s.toFloat() / steps.toFloat()
                    val x = cx - orbR + u * orbR * 2f
                    val env = sin(u * PI.toFloat())
                    val y = cy + sin(u * freq * PI.toFloat() + wPhase) * amp * env
                    if (s == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                val waveCol = when (wIdx) {
                    0 -> Color.White.copy(alpha = (0.18f + audio * 0.24f).coerceIn(0f, 0.48f))
                    1 -> OrbBlue.copy(alpha = 0.26f)
                    else -> OrbYellow.copy(alpha = 0.20f)
                }
                drawPath(
                    path = wavePath,
                    color = waveCol,
                    style = Stroke(width = (1.6.dp.toPx() + audio * 2.dp.toPx()), cap = StrokeCap.Round),
                    blendMode = BlendMode.Screen
                )
            }

            // Luminous heart glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.28f * coreBright + audio * 0.22f).coerceIn(0f, 0.56f)),
                        OrbBlue.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy - orbR * 0.06f),
                    radius = orbR * 0.72f
                ),
                radius = orbR * 0.72f,
                center = center,
                blendMode = BlendMode.Screen
            )

            // Spherical glass vignette around edges
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        Color(0x55000000)
                    ),
                    center = center,
                    radius = orbR
                ),
                radius = orbR,
                center = center
            )

            // Top-left specular soft glass highlight
            val hlCenter = Offset(cx - orbR * 0.28f, cy - orbR * 0.34f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
                    center = hlCenter,
                    radius = orbR * 0.44f
                ),
                radius = orbR * 0.44f,
                center = hlCenter,
                blendMode = BlendMode.Screen
            )
        }

        // 3. Silky iridescent Fresnel rim ring
        val ringRotation = (t * (0.6f + spin * 0.9f) * 180f / PI.toFloat())
        val sweepColors = listOf(
            OrbBlue.copy(alpha = 0.72f + audio * 0.22f),
            OrbRed.copy(alpha = 0.62f + audio * 0.22f),
            OrbYellow.copy(alpha = 0.58f + audio * 0.20f),
            OrbGreen.copy(alpha = 0.68f + audio * 0.22f),
            OrbBlue.copy(alpha = 0.72f + audio * 0.22f)
        )
        drawCircle(
            brush = Brush.sweepGradient(
                colors = sweepColors,
                center = center
            ),
            radius = orbR - 1f,
            center = center,
            style = Stroke(width = (1.8f + audio * 2.2f).dp.toPx()),
            alpha = (0.48f + (sin(ringRotation * 0.03f) * 0.12f) + audio * 0.30f).coerceIn(0.32f, 0.90f)
        )
    }
}

private fun DrawScope.drawPlasmaLobe(
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    alpha: Float
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = alpha),
                color.copy(alpha = alpha * 0.48f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = radius
        ),
        radius = radius,
        center = Offset(cx, cy),
        blendMode = BlendMode.Screen
    )
}
