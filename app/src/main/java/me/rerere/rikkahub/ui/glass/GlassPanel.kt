package me.rerere.rikkahub.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

// ============================================================================
// GlassPanel — Liquid Glass surface for LastChat (fork)
//
// Wraps the kyant0/backdrop library (io.github.kyant0:backdrop:1.0.6,
// Compose 1.10.3 compatible) with presets that mirror the FlClash
// prism_ui LiquidGlassStyle recipes (regular / pill) we extracted:
//
//   Light: tint #8AFDFDFD, contrast +0.4, saturation 2.08
//   Dark : tint surface@0.62, contrast -0.4, saturation 2.84
//   Pill : no RenderEffect blur (haze variant), lighter saturation
//
// Per квант's decision the adaptive tint is sourced ONLY from the content
// behind the glass (the backdrop layer) — Material You is reserved for
// icons/content, NOT the glass tint.
//
// Fallback: on API < 31 (no RenderEffect) we drop to a plain semi-transparent
// [GlassStyle.tint] background with no lens/blur.
// ============================================================================

// --- Capability flags -------------------------------------------------------

/** RenderEffect (blur/colour) needs API 31+. */
val isGlassBlurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** RuntimeShader (lens refraction, chromatic aberration) needs API 33+. */
val isGlassLensSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

// --- Style recipe -----------------------------------------------------------

/**
 * A glass recipe. Mirrors the key knobs of FlClash
 * [prism_ui/lib/liquid_glass.dart `LiquidGlassStyle`].
 */
data class GlassStyle(
    /** Neutral wash painted over the (blurred + lensed) backdrop. */
    val tint: Color,
    val contrast: Float = 0f,
    val saturation: Float = 1.5f,
    /** RenderEffect Gaussian blur radius. 0 = skip (haze variant). */
    val blurDp: Dp = 2.5.dp,
    /** Edge refraction (lens) height + amount. Ignored on API < 33. */
    val lensHeightDp: Dp = 12.dp,
    val lensAmountDp: Dp = 24.dp,
    val highlight: Highlight = Highlight.Default,
    val shadow: Shadow = Shadow.Default,
    val innerShadow: InnerShadow? = null,
) {
    companion object {
        /** Regular glass panel (top bar, side panel). */
        fun regular(isDark: Boolean, surface: Color): GlassStyle =
            if (isDark) GlassStyle(
                tint = surface.copy(alpha = 0.62f),
                contrast = -0.4f,
                saturation = 2.84f,
                blurDp = 2.5.dp,
                lensHeightDp = 12.dp,
                lensAmountDp = 24.dp,
            ) else GlassStyle(
                tint = Color(0x8AFDFDFD),
                contrast = 0.4f,
                saturation = 2.08f,
                blurDp = 2.5.dp,
                lensHeightDp = 12.dp,
                lensAmountDp = 24.dp,
            )

        /** Pill / capsule glass (bottom input bar) — haze variant, no RE blur. */
        fun pill(isDark: Boolean, surface: Color): GlassStyle =
            if (isDark) GlassStyle(
                tint = surface.copy(alpha = 0.48f),
                contrast = -0.4f,
                saturation = 1.925f,
                blurDp = 0.dp,
                lensHeightDp = 8.dp,
                lensAmountDp = 16.dp,
            ) else GlassStyle(
                tint = Color(0x93F4F4F4),
                contrast = 0.4f,
                saturation = 2.1f,
                blurDp = 0.dp,
                lensHeightDp = 8.dp,
                lensAmountDp = 16.dp,
            )
    }
}

// --- Backdrop root ----------------------------------------------------------

/**
 * Creates (and remembers) a [Backdrop] that samples this composable's
 * rendered content. Pass it to [GlassPanel] children so the glass
 * samples *this* layer as its background.
 *
 * Wrap your page body in a [Box] that calls [rememberLayerBackdrop],
 * then hand that [Backdrop] to the floating top/bottom glass bars.
 */
@Composable
fun rememberGlassBackdrop(): Backdrop = rememberLayerBackdrop()

// --- Panel ------------------------------------------------------------------

/**
 * A liquid glass panel: [content] drawn over a blurred, lensed, tinted
 * [backdrop] layer.
 *
 * @param backdrop background layer to sample (usually [rememberGlassBackdrop])
 * @param style    the glass recipe ([GlassStyle.regular] / [GlassStyle.pill])
 * @param shape    clip shape (capsule / rounded rect)
 * @param content  the panel's children
 */
@Composable
fun GlassPanel(
    backdrop: Backdrop,
    style: GlassStyle,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    content: @Composable BoxScope.() -> Unit,
) {
    val useGlass = isGlassBlurSupported

    Box(
        modifier = modifier
            .then(
                if (useGlass) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            // Boost saturation of the sampled backdrop ("vibrancy").
                            vibrancy()
                            if (style.blurDp.value > 0f) {
                                blur(style.blurDp.toPx())
                            }
                            if (style.contrast != 0f || style.saturation != 1f) {
                                colorControls(
                                    contrast = style.contrast,
                                    saturation = style.saturation,
                                )
                            }
                            // Edge refraction (lens) — adaptive by hardware.
                            if (isGlassLensSupported) {
                                lens(
                                    refractionHeight = style.lensHeightDp.toPx(),
                                    refractionAmount = style.lensAmountDp.toPx(),
                                    depthEffect = true,
                                    chromaticAberration = false,
                                )
                            }
                        },
                        highlight = { style.highlight },
                        shadow = { style.shadow },
                        innerShadow = style.innerShadow?.let { inner -> { inner } },
                        // Neutral adaptive wash on top of the glass.
                        onDrawSurface = {
                            drawRect(style.tint, blendMode = BlendMode.SrcOver)
                        },
                    )
                } else {
                    Modifier.background(style.tint)
                }
            )
            .clip(shape),
    ) {
        content()
    }
}

/**
 * Alias of [GlassPanel] for bar-shaped glass (top bar / bottom input bar).
 */
@Composable
fun GlassBar(
    backdrop: Backdrop,
    style: GlassStyle,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    content: @Composable BoxScope.() -> Unit,
) = GlassPanel(
    backdrop = backdrop,
    style = style,
    modifier = modifier,
    shape = shape,
    content = content,
)

// --- Pill <-> rectangle morphing -------------------------------------------

/**
 * A corner-radius shape that morphs from a pill (radius = [pillRadius]) to
 * a rectangle (radius = [rectRadius]) as [progress] goes 0 → 1.
 *
 * Used for the bottom input bar: pill by default, flattens when attachments
 * or multi-line text expand the panel.
 *
 * @param progress 0f = pill, 1f = rectangle
 */
@Composable
fun rememberMorphShape(
    progress: Float,
    pillRadiusDp: Dp = 50.dp,
    rectRadiusDp: Dp = 24.dp,
): Shape {
    return remember(progress, pillRadiusDp, rectRadiusDp) {
        RoundedCornerShape(lerpDp(pillRadiusDp, rectRadiusDp, progress))
    }
}

private fun lerpDp(from: Dp, to: Dp, progress: Float): Dp =
    (from.value + (to.value - from.value) * progress).dp
