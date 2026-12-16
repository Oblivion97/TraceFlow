package com.traceflow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traceflow.core.domain.model.ThemeMode

// Colour slots read like constants at call sites (TfColors.Panel); one slot per theme colour.

/**
 * Brand palette. Art apps keep the chrome neutral so it never competes with the colours on the
 * canvas; a single warm accent marks what is selected. Names are capitalised like constants because
 * call sites read them as `TfColors.Panel`.
 */
@Suppress("ConstructorParameterNaming", "VariableNaming", "LongParameterList", "ktlint:standard:property-naming")
@Immutable
class TfPalette(
    val isDark: Boolean,
    val Workspace: Color,
    val Background: Color,
    val Panel: Color,
    val PanelHigh: Color,
    val PanelHighest: Color,
    val Stroke: Color,
    val Hairline: Color,
    val Text: Color,
    val TextMuted: Color,
    val AccentSoft: Color,
    val Teal: Color,
) {
    val Accent = Color(0xFFFF7A4D)
    val OnAccent = Color(0xFF1A0E09)
    val Paper = Color(0xFFF4F4F2)
    val Danger = Color(0xFFE5484D)
}

val DarkPalette =
    TfPalette(
        isDark = true,
        Workspace = Color(0xFF17181B),
        Background = Color(0xFF141517),
        Panel = Color(0xFF232428),
        PanelHigh = Color(0xFF2D2F34),
        PanelHighest = Color(0xFF383A40),
        Stroke = Color(0xFF3C3E44),
        Hairline = Color.White.copy(alpha = 0.08f),
        Text = Color(0xFFEDEDEF),
        TextMuted = Color(0xFF9EA1AA),
        AccentSoft = Color(0xFF4A2A1F),
        Teal = Color(0xFF5CC8C2),
    )

val LightPalette =
    TfPalette(
        isDark = false,
        Workspace = Color(0xFFD9DADE),
        Background = Color(0xFFF3F3F5),
        Panel = Color(0xFFFFFFFF),
        PanelHigh = Color(0xFFF0F0F3),
        PanelHighest = Color(0xFFE2E3E8),
        Stroke = Color(0xFFD3D5DA),
        Hairline = Color.Black.copy(alpha = 0.08f),
        Text = Color(0xFF1B1C1F),
        TextMuted = Color(0xFF5F626B),
        AccentSoft = Color(0xFFFFE2D6),
        Teal = Color(0xFF138A84),
    )

val LocalTfPalette = staticCompositionLocalOf { DarkPalette }

/** The palette of the current theme. Read it in composition; capture values before draw lambdas. */
val TfColors: TfPalette
    @Composable @ReadOnlyComposable
    get() = LocalTfPalette.current

private fun schemeFor(p: TfPalette) =
    if (p.isDark) {
        darkColorScheme(
            primary = p.Accent,
            onPrimary = p.OnAccent,
            primaryContainer = p.AccentSoft,
            onPrimaryContainer = Color(0xFFFFD9CC),
            secondary = p.Teal,
            background = p.Background,
            onBackground = p.Text,
            surface = p.Panel,
            onSurface = p.Text,
            surfaceVariant = p.PanelHigh,
            onSurfaceVariant = p.TextMuted,
            surfaceContainerLowest = p.Background,
            surfaceContainerLow = Color(0xFF1C1D20),
            surfaceContainer = p.Panel,
            surfaceContainerHigh = p.PanelHigh,
            surfaceContainerHighest = p.PanelHighest,
            outline = p.Stroke,
            outlineVariant = Color(0xFF2E3035),
            error = p.Danger,
        )
    } else {
        lightColorScheme(
            primary = Color(0xFFD9541F),
            onPrimary = Color.White,
            primaryContainer = p.AccentSoft,
            onPrimaryContainer = Color(0xFF3A1406),
            secondary = p.Teal,
            background = p.Background,
            onBackground = p.Text,
            surface = p.Panel,
            onSurface = p.Text,
            surfaceVariant = p.PanelHigh,
            onSurfaceVariant = p.TextMuted,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = p.Background,
            surfaceContainer = p.Panel,
            surfaceContainerHigh = p.PanelHigh,
            surfaceContainerHighest = p.PanelHighest,
            outline = p.Stroke,
            outlineVariant = Color(0xFFE4E5E9),
            error = p.Danger,
        )
    }

private val Shapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

private val Type =
    Typography().let { base ->
        base.copy(
            displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
            headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
        )
    }

/** True when [mode] resolves to the dark palette on this device right now. */
@Composable
fun isDarkTheme(mode: ThemeMode): Boolean =
    when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

/** Dark by default: a dim, neutral frame makes colour judgement on the canvas easier. */
@Composable
fun TraceFlowTheme(
    mode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val palette = if (isDarkTheme(mode)) DarkPalette else LightPalette
    CompositionLocalProvider(LocalTfPalette provides palette) {
        MaterialTheme(colorScheme = schemeFor(palette), shapes = Shapes, typography = Type, content = content)
    }
}
