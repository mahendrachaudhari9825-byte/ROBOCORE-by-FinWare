package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.BackgroundStyle
import com.example.model.StudioPalette
import com.example.model.ThemeAccent
import com.example.model.ThemePolarity

val RobocoreShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

data class StudioThemeTokens(
    val palette: StudioPalette = StudioPalette.CYBER_STUDIO,
    val backgroundGradient: List<Color> = listOf(StudioObsidian, CinemaIndigo, CinemaPlum),
    val faceBackdropGradient: List<Color> = listOf(Color(0xFF050A18), Color(0xFF10193A), Color(0xFF240F38)),
    val cardGradient: List<Color> = listOf(Color(0xE617223B), Color(0xE60D1324)),
    val bezelTopHighlight: Color = GunmetalHighlight,
    val bezelBottomShadow: Color = GunmetalShadow,
    val primaryGlow: Color = CyanPrimary,
    val secondaryGlow: Color = NeonMagenta,
    val tertiaryGlow: Color = HoloViolet,
    val chromaticGradientsEnabled: Boolean = true
)

val LocalStudioColors = staticCompositionLocalOf { StudioThemeTokens() }

fun accentColorFor(accent: ThemeAccent): Color = when (accent) {
    ThemeAccent.CYAN -> CyanPrimary
    ThemeAccent.BLUE -> SoftBlueAccent
    ThemeAccent.GREEN -> EmeraldAccent
    ThemeAccent.AMBER -> AmberAccent
    ThemeAccent.MAGENTA -> NeonMagenta
    ThemeAccent.VIOLET -> HoloViolet
}

fun studioTokensFor(
    palette: StudioPalette,
    polarity: ThemePolarity,
    accent: ThemeAccent,
    backgroundStyle: BackgroundStyle,
    chromaticGradientsEnabled: Boolean
): StudioThemeTokens {
    val accentPrimary = accentColorFor(accent)
    val isDark = polarity == ThemePolarity.DARK
    val useDeepBlack = backgroundStyle == BackgroundStyle.PURE_BLACK && isDark

    return when (palette) {
        StudioPalette.CYBER_STUDIO -> StudioThemeTokens(
            palette = palette,
            backgroundGradient = if (!isDark) {
                listOf(Color(0xFFEAF2FF), Color(0xFFDCD8FF), Color(0xFFF6DDF0))
            } else if (useDeepBlack) {
                listOf(Color(0xFF02040A), Color(0xFF070D1F), Color(0xFF12061E))
            } else {
                listOf(StudioObsidian, CinemaIndigo, CinemaPlum)
            },
            faceBackdropGradient = if (!isDark) {
                listOf(Color(0xFF131D3A), Color(0xFF1F2A56), Color(0xFF331B4B))
            } else {
                listOf(Color(0xFF040918), Color(0xFF0E1D42), Color(0xFF281040))
            },
            cardGradient = if (isDark) {
                listOf(Color(0xEB1A2644), Color(0xEB0E1426))
            } else {
                listOf(Color(0xF2FFFFFF), Color(0xF2DCE7FA))
            },
            bezelTopHighlight = if (isDark) Color(0x5280EAFF) else ChromeLightRim,
            bezelBottomShadow = if (isDark) Color(0xB3030610) else ChromeDarkRim,
            primaryGlow = accentPrimary,
            secondaryGlow = NeonMagenta,
            tertiaryGlow = HoloViolet,
            chromaticGradientsEnabled = chromaticGradientsEnabled
        )

        StudioPalette.SYNTHWAVE_PRISM -> StudioThemeTokens(
            palette = palette,
            backgroundGradient = if (!isDark) {
                listOf(Color(0xFFF2E8FF), Color(0xFFFFE2EC), Color(0xFFDDF5FF))
            } else if (useDeepBlack) {
                listOf(Color(0xFF06030F), Color(0xFF140724), Color(0xFF210824))
            } else {
                listOf(SynthMidnight, SynthHorizon, Color(0xFF381038))
            },
            faceBackdropGradient = listOf(Color(0xFF120726), Color(0xFF29114A), Color(0xFF42123C)),
            cardGradient = if (isDark) {
                listOf(Color(0xEB271845), Color(0xEB140B29))
            } else {
                listOf(Color(0xF2FFFFFF), Color(0xF2EADCF8))
            },
            bezelTopHighlight = if (isDark) Color(0x59FF70B8) else ChromeLightRim,
            bezelBottomShadow = if (isDark) Color(0xB8070212) else ChromeDarkRim,
            primaryGlow = NeonMagenta,
            secondaryGlow = CyanPrimary,
            tertiaryGlow = AmberAccent,
            chromaticGradientsEnabled = chromaticGradientsEnabled
        )

        StudioPalette.HOLO_EMERALD -> StudioThemeTokens(
            palette = palette,
            backgroundGradient = if (!isDark) {
                listOf(Color(0xFFE2FFF4), Color(0xFFD7EEFF), Color(0xFFE4F8F2))
            } else if (useDeepBlack) {
                listOf(Color(0xFF020B0D), Color(0xFF04181E), Color(0xFF07212C))
            } else {
                listOf(HoloAbyss, HoloTealDeep, Color(0xFF0E2342))
            },
            faceBackdropGradient = listOf(Color(0xFF031417), Color(0xFF072C33), Color(0xFF0D234A)),
            cardGradient = if (isDark) {
                listOf(Color(0xEB0E2E36), Color(0xEB071820))
            } else {
                listOf(Color(0xF2FFFFFF), Color(0xF2D5F3EB))
            },
            bezelTopHighlight = if (isDark) Color(0x5200FF9D) else ChromeLightRim,
            bezelBottomShadow = if (isDark) Color(0xB3020A0C) else ChromeDarkRim,
            primaryGlow = EmeraldAccent,
            secondaryGlow = CyanPrimary,
            tertiaryGlow = SoftBlueAccent,
            chromaticGradientsEnabled = chromaticGradientsEnabled
        )

        StudioPalette.SOLAR_PLASMA -> StudioThemeTokens(
            palette = palette,
            backgroundGradient = if (!isDark) {
                listOf(Color(0xFFFFF0DD), Color(0xFFFFDFDF), Color(0xFFE2F5FA))
            } else if (useDeepBlack) {
                listOf(Color(0xFF0C0506), Color(0xFF1E0B0F), Color(0xFF131424))
            } else {
                listOf(PlasmaCharcoal, PlasmaEmber, Color(0xFF142136))
            },
            faceBackdropGradient = listOf(Color(0xFF17080B), Color(0xFF34131B), Color(0xFF13253D)),
            cardGradient = if (isDark) {
                listOf(Color(0xEB30181F), Color(0xEB180C12))
            } else {
                listOf(Color(0xF2FFFFFF), Color(0xF2FAE2D5))
            },
            bezelTopHighlight = if (isDark) Color(0x59FFB800) else ChromeLightRim,
            bezelBottomShadow = if (isDark) Color(0xB80A0305) else ChromeDarkRim,
            primaryGlow = AmberAccent,
            secondaryGlow = CoralFlame,
            tertiaryGlow = CyanPrimary,
            chromaticGradientsEnabled = chromaticGradientsEnabled
        )
    }
}

@Composable
fun RobocoreTheme(
    polarity: ThemePolarity = ThemePolarity.DARK,
    accent: ThemeAccent = ThemeAccent.CYAN,
    studioPalette: StudioPalette = StudioPalette.CYBER_STUDIO,
    chromaticGradientsEnabled: Boolean = true,
    backgroundStyle: BackgroundStyle = BackgroundStyle.DEEP_CHARCOAL,
    content: @Composable () -> Unit
) {
    val tokens = studioTokensFor(
        palette = studioPalette,
        polarity = polarity,
        accent = accent,
        backgroundStyle = backgroundStyle,
        chromaticGradientsEnabled = chromaticGradientsEnabled
    )

    val primary = if (polarity == ThemePolarity.DARK) {
        when (studioPalette) {
            StudioPalette.CYBER_STUDIO -> accentColorFor(accent)
            StudioPalette.SYNTHWAVE_PRISM -> NeonMagenta
            StudioPalette.HOLO_EMERALD -> EmeraldAccent
            StudioPalette.SOLAR_PLASMA -> AmberAccent
        }
    } else {
        when (studioPalette) {
            StudioPalette.CYBER_STUDIO -> Color(0xFF007EA7)
            StudioPalette.SYNTHWAVE_PRISM -> Color(0xFFC2185B)
            StudioPalette.HOLO_EMERALD -> Color(0xFF007953)
            StudioPalette.SOLAR_PLASMA -> Color(0xFFC75B00)
        }
    }

    val colorScheme = if (polarity == ThemePolarity.DARK) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF030B14),
            primaryContainer = primary.copy(alpha = 0.20f),
            onPrimaryContainer = primary,
            secondary = tokens.secondaryGlow,
            onSecondary = Color(0xFF0A0612),
            secondaryContainer = tokens.secondaryGlow.copy(alpha = 0.18f),
            onSecondaryContainer = TextHighDark,
            tertiary = tokens.tertiaryGlow,
            onTertiary = Color.White,
            background = tokens.backgroundGradient.first(),
            onBackground = TextHighDark,
            surface = ObsidianSurface,
            onSurface = TextHighDark,
            surfaceVariant = SlateCard,
            onSurfaceVariant = TextMutedDark,
            outline = SlateBorder,
            error = StatusError,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.16f),
            onPrimaryContainer = primary,
            secondary = tokens.secondaryGlow,
            onSecondary = Color.White,
            secondaryContainer = LightLabCard,
            onSecondaryContainer = TextHighLight,
            tertiary = tokens.tertiaryGlow,
            onTertiary = Color.White,
            background = tokens.backgroundGradient.first(),
            onBackground = TextHighLight,
            surface = LightLabSurface,
            onSurface = TextHighLight,
            surfaceVariant = LightLabCard,
            onSurfaceVariant = TextMutedLight,
            outline = LightLabBorder,
            error = StatusError,
            onError = Color.White
        )
    }

    CompositionLocalProvider(LocalStudioColors provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RobocoreTypography,
            shapes = RobocoreShapes,
            content = content
        )
    }
}
