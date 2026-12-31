package com.example.llegadadelbebe.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Sistema Visual "Nido Cálido" — Llegada del Bebé (Ethan Eduardo)
 * Diseñado con Stitch Design (Opción A: Algodón, Cielo & Salvia):
 * 1. Modo Día ("Nido Cálido"): fondo crema algodón suave (#FDFBF7), blanco nube (#FFFFFF),
 *    azul cielo empolvado (#4A90C2), salvia tierna (#5E9E8F) y rosa durazno (#E08E86).
 * 2. Modo Oscuro ("Noche de Cuna AMOLED"): negro puro OLED (#000000), tarjetas azul noche cálido
 *    (#0B1220) y acentos luminosos suaves sin bloques blancos encandilantes de noche.
 */

// --- Paleta Base Nido Cálido (Modo Día) ---
val NidoCreamBackground = Color(0xFFFDFBF7)
val NidoCloudSurface = Color(0xFFFFFFFF)
val NidoLinenSurfaceVariant = Color(0xFFF7F3EC)
val NidoLinenHigh = Color(0xFFEFEAE0)
val NidoOutline = Color(0xFF8A919A)
val NidoOutlineHairline = Color(0xFFE6E2DA)

val NidoSkyPrimary = Color(0xFF4A90C2)
val NidoSkyPrimaryContainer = Color(0xFFE6F2FF)
val NidoSkyOnPrimaryContainer = Color(0xFF003450)

val NidoSageSecondary = Color(0xFF5E9E8F)
val NidoSageSecondaryContainer = Color(0xFFE8F5F1)
val NidoSageOnSecondaryContainer = Color(0xFF015144)

val NidoPeachTertiary = Color(0xFFE08E86)
val NidoPeachTertiaryContainer = Color(0xFFFFEDEA)
val NidoPeachOnTertiaryContainer = Color(0xFF72342F)

val NidoTextPrimary = Color(0xFF191C1F)
val NidoTextSecondary = Color(0xFF585F67)

// --- Paleta Base Noche de Cuna AMOLED (Modo Oscuro) ---
val CunaAmoledBlack = Color(0xFF000000)
val CunaNightSurface = Color(0xFF0B1220)
val CunaNightSurfaceLow = Color(0xFF060A12)
val CunaNightSurfaceHigh = Color(0xFF131D31)
val CunaNightOutline = Color(0xFF5E6B7D)
val CunaNightOutlineHairline = Color(0xFF1D293D)

val CunaSkyPrimary = Color(0xFF63B3ED)
val CunaSkyPrimaryContainer = Color(0xFF112B45)
val CunaSkyOnPrimaryContainer = Color(0xFFCBE6FF)

val CunaSageSecondary = Color(0xFF7EC4B4)
val CunaSageSecondaryContainer = Color(0xFF0F2D27)
val CunaSageOnSecondaryContainer = Color(0xFFADF0DE)

val CunaPeachTertiary = Color(0xFFF4A9A1)
val CunaPeachTertiaryContainer = Color(0xFF361818)
val CunaPeachOnTertiaryContainer = Color(0xFFFFDAD6)

val CunaTextPrimary = Color(0xFFEEF2F6)
val CunaTextSecondary = Color(0xFF9BA5B4)

val BabyBoyLightColorScheme = lightColorScheme(
    primary = NidoSkyPrimary,
    onPrimary = Color.White,
    primaryContainer = NidoSkyPrimaryContainer,
    onPrimaryContainer = NidoSkyOnPrimaryContainer,
    secondary = NidoSageSecondary,
    onSecondary = Color.White,
    secondaryContainer = NidoSageSecondaryContainer,
    onSecondaryContainer = NidoSageOnSecondaryContainer,
    tertiary = NidoPeachTertiary,
    onTertiary = Color.White,
    tertiaryContainer = NidoPeachTertiaryContainer,
    onTertiaryContainer = NidoPeachOnTertiaryContainer,
    background = NidoCreamBackground,
    onBackground = NidoTextPrimary,
    surface = NidoCloudSurface,
    onSurface = NidoTextPrimary,
    surfaceVariant = NidoLinenSurfaceVariant,
    onSurfaceVariant = NidoTextSecondary,
    outline = NidoOutline,
    outlineVariant = NidoOutlineHairline,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFEDEA),
    onErrorContainer = Color(0xFF7A1D1D)
)

val BabyBoyAmoledDarkColorScheme = darkColorScheme(
    primary = CunaSkyPrimary,
    onPrimary = Color(0xFF001E30),
    primaryContainer = CunaSkyPrimaryContainer,
    onPrimaryContainer = CunaSkyOnPrimaryContainer,
    secondary = CunaSageSecondary,
    onSecondary = Color(0xFF00201A),
    secondaryContainer = CunaSageSecondaryContainer,
    onSecondaryContainer = CunaSageOnSecondaryContainer,
    tertiary = CunaPeachTertiary,
    onTertiary = Color(0xFF3A0A08),
    tertiaryContainer = CunaPeachTertiaryContainer,
    onTertiaryContainer = CunaPeachOnTertiaryContainer,
    background = CunaAmoledBlack,
    onBackground = CunaTextPrimary,
    surface = CunaNightSurface,
    onSurface = CunaTextPrimary,
    surfaceVariant = CunaNightSurfaceHigh,
    onSurfaceVariant = CunaTextSecondary,
    outline = CunaNightOutline,
    outlineVariant = CunaNightOutlineHairline,
    error = Color(0xFFFF897D),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF321214),
    onErrorContainer = Color(0xFFFFB4AB)
)

/**
 * Tokens semánticos maternales que se adaptan con precisión entre Modo Día y Noche AMOLED,
 * erradicando por completo los colores claros hardcodeados en banners, tarjetas tomadas y alertas.
 */
@Immutable
data class MaternalSemanticColors(
    val warningBg: Color,
    val warningBorder: Color,
    val warningText: Color,
    val dangerBg: Color,
    val dangerBorder: Color,
    val dangerText: Color,
    val successBg: Color,
    val successBorder: Color,
    val successText: Color,
    val infoBg: Color,
    val infoBorder: Color,
    val infoText: Color,
    val diaryGradientStart: Color,
    val diaryGradientMid: Color,
    val diaryGradientEnd: Color,
    val diaryBorder: Color,
    val diaryInnerSurface: Color,
    val diaryTitleText: Color,
    val diaryBodyText: Color,
    val momAccent: Color,
    val momContainer: Color,
    val momOnContainer: Color,
    val dadAccent: Color,
    val dadContainer: Color,
    val dadOnContainer: Color,
    val heroTintStart: Color,
    val heroTintEnd: Color,
    val photoFrameBg: Color,
    val isDark: Boolean
)

val LightMaternalColors = MaternalSemanticColors(
    warningBg = Color(0xFFFFF4E5),
    warningBorder = Color(0xFFF2B872),
    warningText = Color(0xFF6E3900),
    dangerBg = Color(0xFFFFF0EE),
    dangerBorder = Color(0xFFF0A39A),
    dangerText = Color(0xFF9E2A2B),
    successBg = Color(0xFFECF7F3),
    successBorder = Color(0xFF8EC7B8),
    successText = Color(0xFF1B5E4B),
    infoBg = Color(0xFFEAF4FC),
    infoBorder = Color(0xFF9BC6E8),
    infoText = Color(0xFF154E78),
    diaryGradientStart = Color(0xFFFFF1EC),
    diaryGradientMid = Color(0xFFEFF6FB),
    diaryGradientEnd = Color(0xFFEDF7F3),
    diaryBorder = Color(0xFFE7CFC8),
    diaryInnerSurface = Color(0xFFFFFDFA),
    diaryTitleText = Color(0xFF7A3A33),
    diaryBodyText = Color(0xFF2D3136),
    momAccent = NidoPeachTertiary,
    momContainer = NidoPeachTertiaryContainer,
    momOnContainer = NidoPeachOnTertiaryContainer,
    dadAccent = NidoSkyPrimary,
    dadContainer = NidoSkyPrimaryContainer,
    dadOnContainer = NidoSkyOnPrimaryContainer,
    heroTintStart = Color(0xFFEBF4FC),
    heroTintEnd = Color(0xFFFDFBF7),
    photoFrameBg = Color(0xFFF9F6F0),
    isDark = false
)

val DarkMaternalColors = MaternalSemanticColors(
    warningBg = Color(0xFF2F1A04),
    warningBorder = Color(0xFF7C4A15),
    warningText = Color(0xFFFFDCC3),
    dangerBg = Color(0xFF321214),
    dangerBorder = Color(0xFF6E2A2E),
    dangerText = Color(0xFFFFB4AB),
    successBg = Color(0xFF0D2822),
    successBorder = Color(0xFF265D4E),
    successText = Color(0xFFA7E8D6),
    infoBg = Color(0xFF0F2538),
    infoBorder = Color(0xFF28537A),
    infoText = Color(0xFFCBE6FF),
    diaryGradientStart = Color(0xFF241416),
    diaryGradientMid = Color(0xFF0E1A2A),
    diaryGradientEnd = Color(0xFF0D211D),
    diaryBorder = Color(0xFF42282B),
    diaryInnerSurface = Color(0xFF0B1220),
    diaryTitleText = Color(0xFFF4A9A1),
    diaryBodyText = Color(0xFFE3E8EF),
    momAccent = CunaPeachTertiary,
    momContainer = CunaPeachTertiaryContainer,
    momOnContainer = CunaPeachOnTertiaryContainer,
    dadAccent = CunaSkyPrimary,
    dadContainer = CunaSkyPrimaryContainer,
    dadOnContainer = CunaSkyOnPrimaryContainer,
    heroTintStart = Color(0xFF0D1E31),
    heroTintEnd = Color(0xFF0B1220),
    photoFrameBg = Color(0xFF131D31),
    isDark = true
)

val LocalMaternalColors = staticCompositionLocalOf { LightMaternalColors }
