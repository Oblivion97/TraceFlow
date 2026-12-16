package com.traceflow.ui.glass

import android.graphics.BlurMaskFilter
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.traceflow.core.domain.GlassMath
import com.traceflow.core.domain.Pt
import com.traceflow.ui.theme.TfColors

/**
 * Liquid Glass: draws what's behind (the [LocalBackdrop]) through a lens. The middle is clear; near
 * the rim the image bends and splits slightly by colour, like the edge of a real glass lens. On top:
 * a tint for light or dark mode, a glint and a specular rim that face the light (see [LocalGlassLight]).
 *
 * Needs Android 13 for the lens (AGSL); Android 12 gets frosted glass; older versions a translucent tint.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    elevation: Dp = 12.dp,
    tint: Color? = null,
): Modifier =
    composed {
        val backdrop = LocalBackdrop.current
        val light = LocalGlassLight.current
        val palette = TfColors
        val density = LocalDensity.current
        val screen = LocalConfiguration.current
        val screenPx =
            with(density) { Size(screen.screenWidthDp.dp.toPx(), screen.screenHeightDp.dp.toPx()) }
        val glassLayer = rememberGraphicsLayer()
        val pos = remember { mutableStateOf(Offset.Zero) }
        val cache = remember { EffectCache() }
        // Nothing behind to bend (dialogs, menus): frost instead, so text stays readable.
        val tintColor = tint ?: if (backdrop == null) palette.GlassFrost else palette.GlassTint
        val rim = palette.GlassRim
        val rimSoft = palette.GlassRimSoft
        val glint = palette.GlassGlint
        val dark = palette.isDark

        val shadowColor = palette.GlassShadow
        this
            .onGloballyPositioned { pos.value = it.positionInRoot() }
            .drawWithContent {
                val outline = shape.createOutline(size, layoutDirection, this)
                val path = Path().apply { addOutline(outline) }
                // Soft shadow outside the glass only: a platform elevation shadow would show through.
                if (elevation > 0.dp) drawSoftShadow(path, shadowColor, elevation.toPx())
                clipPath(path) {
                    if (backdrop != null && backdrop.ready) {
                        drawBackdrop(backdrop, glassLayer, pos.value, cache, radiusOf(outline), tintColor, dark)
                    }
                    drawRect(tintColor)
                    // Glint where the light hits.
                    val lp =
                        Offset(
                            light.value.x * screenPx.width - pos.value.x,
                            light.value.y * screenPx.height - pos.value.y,
                        )
                    drawRect(
                        Brush.radialGradient(
                            listOf(glint, Color.Transparent),
                            center = lp,
                            radius = maxOf(size.width, size.height) * 0.75f,
                        ),
                    )
                }
                drawRim(outline, light.value, pos.value, screenPx, rim, rimSoft)
                drawContent()
            }
    }

private fun DrawScope.drawSoftShadow(
    path: Path,
    color: Color,
    elevationPx: Float,
) {
    val paint =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            maskFilter = BlurMaskFilter(elevationPx * SHADOW_SPREAD, BlurMaskFilter.Blur.NORMAL)
        }
    drawContext.canvas.nativeCanvas.apply {
        save()
        // Cut the glass shape out, so the shadow never darkens the glass itself.
        clipOutPath(path.asAndroidPath())
        translate(0f, elevationPx * 0.45f)
        drawPath(path.asAndroidPath(), paint)
        restore()
    }
}

/** Keeps the compiled shader and its effect until the panel's size or look changes. */
internal class EffectCache {
    var key: Any? = null
    var effect: RenderEffect? = null
    var shader: Any? = null // RuntimeShader on Android 13+; compiling it is the expensive part
}

private fun radiusOf(o: Outline): Float =
    when (o) {
        is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
        else -> 0f
    }

/** Draws [backdrop] behind a panel at [pos] (window coordinates) through the lens and blur. */
internal fun DrawScope.drawBackdrop(
    backdrop: Backdrop,
    glassLayer: GraphicsLayer,
    pos: Offset,
    cache: EffectCache,
    radius: Float,
    tint: Color,
    dark: Boolean,
) {
    val lens = GlassMath.lens(size.width, size.height, density)
    // Record a margin around the panel so the blur and the outward bend have real pixels to use.
    val margin = lens.band + lens.strength
    val w = size.width + 2 * margin
    val h = size.height + 2 * margin
    val key = listOf(size, radius, tint, dark)
    if (cache.key != key) {
        cache.key = key
        cache.effect = effectFor(cache, size, radius, margin, lens, dark)
    }
    glassLayer.renderEffect = cache.effect
    val dx = backdrop.origin.x - pos.x + margin
    val dy = backdrop.origin.y - pos.y + margin
    glassLayer.record(size = IntSize(w.toInt(), h.toInt())) {
        translate(dx, dy) { drawLayer(backdrop.layer) }
    }
    translate(-margin, -margin) { drawLayer(glassLayer) }
}

private fun effectFor(
    cache: EffectCache,
    size: Size,
    radius: Float,
    margin: Float,
    lens: GlassMath.Lens,
    dark: Boolean,
): RenderEffect? {
    val blurPx = if (dark) BLUR_DARK else BLUR_LIGHT
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            lensEffect(
                cache,
                size,
                radius,
                margin,
                lens,
                blurPx,
                dark,
            )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> BlurEffect(blurPx * 4, blurPx * 4, TileMode.Clamp)
        else -> null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun lensEffect(
    cache: EffectCache,
    size: Size,
    radius: Float,
    margin: Float,
    lens: GlassMath.Lens,
    blurPx: Float,
    dark: Boolean,
): RenderEffect {
    val shader = (cache.shader as? RuntimeShader) ?: RuntimeShader(LENS_AGSL).also { cache.shader = it }
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("origin", margin, margin)
    shader.setFloatUniform("layerSize", size.width + 2 * margin, size.height + 2 * margin)
    shader.setFloatUniform("radius", radius)
    shader.setFloatUniform("band", lens.band)
    shader.setFloatUniform("strength", lens.strength)
    shader.setFloatUniform("chroma", CHROMA)
    shader.setFloatUniform("saturation", if (dark) 1.5f else 1.8f)
    shader.setFloatUniform("brightness", if (dark) 0.92f else 1.05f)
    val lensFx = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
    val blur = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, android.graphics.Shader.TileMode.CLAMP)
    // Bend first (inner), then blur (outer): the lens reads the layer in its own coordinates.
    return android.graphics.RenderEffect.createChainEffect(blur, lensFx).asComposeRenderEffect()
}

/** Two bright arcs on opposite edges of the rim, turned to face the light. */
private fun DrawScope.drawRim(
    outline: Outline,
    light: Offset,
    pos: Offset,
    screen: Size,
    rim: Color,
    rimSoft: Color,
) {
    val cx = (pos.x + size.width / 2) / screen.width
    val cy = (pos.y + size.height / 2) / screen.height
    // rimAngle is 0 when the light is straight above; a sweep gradient starts at 3 o'clock.
    val angle = GlassMath.rimAngle(cx, cy, Pt(light.x, light.y)) - 90f
    val stroke = 1.2.dp.toPx()
    drawOutline(outline, rimSoft.copy(alpha = rimSoft.alpha * 0.5f), style = Stroke(stroke))
    drawOutline(outline, rimBrush(angle, rim, rimSoft), style = Stroke(stroke))
}

private fun rimBrush(
    angleDeg: Float,
    rim: Color,
    rimSoft: Color,
): Brush =
    object : ShaderBrush() {
        override fun createShader(size: Size): Shader {
            val clear = android.graphics.Color.TRANSPARENT
            val colors = intArrayOf(rim.toArgb(), clear, clear, rimSoft.toArgb(), clear, clear, rim.toArgb())
            val stops = floatArrayOf(0f, 0.14f, 0.36f, 0.5f, 0.64f, 0.86f, 1f)
            return android.graphics.SweepGradient(size.width / 2, size.height / 2, colors, stops).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setRotate(angleDeg, size.width / 2, size.height / 2) })
            }
        }
    }

private const val SHADOW_SPREAD = 1.2f
private const val BLUR_LIGHT = 3f
private const val BLUR_DARK = 4f
private const val CHROMA = 0.022f

/**
 * The lens. Coordinates are in the recorded layer (panel plus margin). Inside the rim band the sample
 * point moves outward along the rim's normal, so content beyond the edge bends into view; red, green
 * and blue move by slightly different amounts for the faint colour fringe of real glass.
 */
private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 origin;
uniform float2 layerSize;
uniform float radius;
uniform float band;
uniform float strength;
uniform float chroma;
uniform float saturation;
uniform float brightness;

float sdf(float2 p) {
    float2 q = abs(p - size * 0.5) - (size * 0.5 - radius);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 coord) {
    float2 p = coord - origin;
    float d = sdf(p);
    float inside = -d;
    float2 n = float2(sdf(p + float2(1.0, 0.0)) - sdf(p - float2(1.0, 0.0)),
                      sdf(p + float2(0.0, 1.0)) - sdf(p - float2(0.0, 1.0)));
    n = n / max(length(n), 0.0001);
    float t = clamp(1.0 - inside / band, 0.0, 1.0);
    float m = t * t * (3.0 - 2.0 * t);
    float2 off = n * m * strength;
    // Never read outside the recorded layer: there is nothing there but transparent black.
    float2 lo = float2(1.0);
    float2 hi = layerSize - 1.0;
    half4 s0 = content.eval(clamp(coord, lo, hi));
    half4 sr = content.eval(clamp(coord + off * (1.0 + chroma), lo, hi));
    half4 sg = content.eval(clamp(coord + off, lo, hi));
    half4 sb = content.eval(clamp(coord + off * (1.0 - chroma), lo, hi));
    // Past the edge of the screen there is nothing to bend in: use the pixel straight behind.
    if (sr.a < 0.5) { sr = s0; }
    if (sg.a < 0.5) { sg = s0; }
    if (sb.a < 0.5) { sb = s0; }
    half a = sg.a;
    // Colours arrive premultiplied; boost saturation on the straight colour, then premultiply again.
    half3 c = half3(sr.r, sg.g, sb.b) / max(a, 0.001);
    half l = dot(c, half3(0.299, 0.587, 0.114));
    c = clamp(mix(half3(l), c, half(saturation)) * half(brightness), 0.0, 1.0);
    return half4(c * a, a);
}
"""
