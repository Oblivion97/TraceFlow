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
import com.traceflow.ui.glass.LocalGlassLight
import com.traceflow.ui.glass.rememberGlassLight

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
    val Accent: Color,
    val AccentEnd: Color,
    val OnAccent: Color,
    // Liquid Glass: tint over the bent backdrop, rim highlights, glint, shadow, the selection lens.
    val GlassTint: Color,
    val GlassRim: Color,
    val GlassRimSoft: Color,
    val GlassGlint: Color,
    val GlassShadow: Color,
    val LensFill: Color,
    /** Glass with nothing to bend (dialogs, menus): frosted and more opaque so text stays readable. */
    val GlassFrost: Color,
    /** Popup menus over the canvas: real glass, but tinted more than panels so menu text stays readable. */
    val GlassMenuTint: Color,
    val Aurora: List<Color>,
) {
    val Paper = Color(0xFFF4F4F2)
    val Danger = Color(0xFFE5484D)
}

val DarkPalette =
    TfPalette(
        isDark = true,
        Workspace = Color(0xFF0B0C12),
        Background = Color(0xFF06070C),
        Panel = Color(0xFF1C1C24),
        PanelHigh = Color(0xFF26262F),
        PanelHighest = Color(0xFF32323D),
        Stroke = Color(0xFF3A3A46),
        Hairline = Color.White.copy(alpha = 0.09f),
        Text = Color(0xFFF5F5F7),
        TextMuted = Color(0xFFB4B6C2),
        AccentSoft = Color(0x389D8FFF),
        Teal = Color(0xFF64D2FF),
        Accent = Color(0xFF9D8FFF),
        AccentEnd = Color(0xFFFF6EC7),
        OnAccent = Color(0xFF120E2E),
        // Smoke-tinted glass, so light text stays readable even over a white drawing page.
        GlassTint = Color(0x8C2A2A34),
        GlassRim = Color.White.copy(alpha = 0.62f),
        GlassRimSoft = Color.White.copy(alpha = 0.3f),
        GlassGlint = Color.White.copy(alpha = 0.12f),
        GlassShadow = Color.Black.copy(alpha = 0.6f),
        LensFill = Color.White.copy(alpha = 0.2f),
        GlassFrost = Color(0xD91E1E26),
        GlassMenuTint = Color(0xA62A2A34),
        Aurora = listOf(Color(0xFF5B3DF5), Color(0xFFD6338F), Color(0xFF0A6CFF), Color(0xFFFF9F0A)),
    )

val LightPalette =
    TfPalette(
        isDark = false,
        Workspace = Color(0xFFE4E6F2),
        Background = Color(0xFFEEF0FB),
        Panel = Color(0xFFFFFFFF),
        PanelHigh = Color(0xFFF2F2F8),
        PanelHighest = Color(0xFFE3E4EE),
        Stroke = Color(0xFFD3D5E0),
        Hairline = Color(0x14111326),
        Text = Color(0xFF111326),
        TextMuted = Color(0xFF4D5170),
        AccentSoft = Color(0x246D5DFC),
        Teal = Color(0xFF0A84FF),
        Accent = Color(0xFF6D5DFC),
        AccentEnd = Color(0xFFFF6EC7),
        OnAccent = Color.White,
        GlassTint = Color(0x1FFFFFFF),
        GlassRim = Color.White.copy(alpha = 0.98f),
        GlassRimSoft = Color.White.copy(alpha = 0.55f),
        GlassGlint = Color.White.copy(alpha = 0.4f),
        GlassShadow = Color(0x3328286E),
        LensFill = Color.White.copy(alpha = 0.6f),
        GlassFrost = Color(0xD9F8F8FD),
        GlassMenuTint = Color(0x8CF8F8FD),
        Aurora = listOf(Color(0xFF8F7BFF), Color(0xFFFF8FD1), Color(0xFF5FD0FF), Color(0xFFFFD27A)),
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
            onPrimaryContainer = Color(0xFFE6E1FF),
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
            primary = p.Accent,
            onPrimary = p.OnAccent,
            primaryContainer = p.AccentSoft,
            onPrimaryContainer = Color(0xFF221A6B),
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
            // Large titles, Apple-style: bold and tight.
            displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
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
    val light = rememberGlassLight()
    CompositionLocalProvider(LocalTfPalette provides palette, LocalGlassLight provides light) {
        MaterialTheme(colorScheme = schemeFor(palette), shapes = Shapes, typography = Type, content = content)
    }
}
