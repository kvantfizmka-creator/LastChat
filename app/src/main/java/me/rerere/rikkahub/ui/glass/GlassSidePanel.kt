package me.rerere.rikkahub.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

// ============================================================================
// GlassSidePanel — Apple Messages style expandable left button
//
// Collapsed: glassy pill button with "+".
// Expanded:  vertical list of items (icon + text) sliding out above.
//
// Animation model (ported from FlClash droplet spring):
//   - panel scales from 0.25 → 1.0 with a spring overshoot
//   - items stagger in with ~8% delay each
//   - closing is reverse
// ============================================================================

// --- Data model -------------------------------------------------------------

data class SidePanelItem(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
)

// --- Composable -------------------------------------------------------------

@Composable
fun GlassSidePanel(
    backdrop: Backdrop,
    items: List<SidePanelItem>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 44.dp,
    itemHeight: Dp = 48.dp,
) {
    val isDark = isSystemInDarkTheme()
    val surface = MaterialTheme.colorScheme.surface

    // Droplet spring progress (0=collapsed, 1=expanded)
    var progress by remember { mutableFloatStateOf(if (expanded) 1f else 0f) }

    LaunchedEffect(expanded) {
        val from = progress.toDouble()
        val to = if (expanded) 1.0 else 0.0
        val steps = 20
        for (i in 1..steps) {
            val t = i.toDouble() / steps
            val eased: Double = if (expanded) {
                val raw = 1.0 - (1.0 - t).pow(3.0)
                val overshoot = 1.0 + 0.06 * sin(PI * t / 2.0) * (1.0 - t)
                raw * overshoot
            } else {
                t * t
            }
            progress = (from + (to - from) * eased.coerceIn(0.0, 1.1)).toFloat()
            delay(16)
        }
        progress = to.toFloat()
    }

    val isExpanded = progress > 0.5f

    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomStart,
    ) {
        // --- Expanded list (appears above the button) ---
        if (items.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .width(240.dp)
                    .align(Alignment.BottomStart)
                    .padding(start = 4.dp)
                    .alpha(progress)
                    .graphicsLayer {
                        val s = 0.25f + 0.75f * progress
                        scaleX = s
                        scaleY = s
                        this.transformOrigin = TransformOrigin(0f, 1f)
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { RoundedCornerShape(24.dp) },
                        effects = {
                            vibrancy()
                            blur(2.dp.toPx())
                            if (isGlassLensSupported) {
                                lens(8f.dp.toPx(), 16f.dp.toPx())
                            }
                        },
                        onDrawSurface = {
                            drawRect(surface.copy(alpha = 0.55f))
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items.forEachIndexed { index, item ->
                    val itemDelay = index * 0.08f
                    val itemProgress = ((progress - itemDelay) / (1f - itemDelay)).coerceIn(0f, 1f)

                    Row(
                        modifier = Modifier
                            .height(itemHeight)
                            .alpha(itemProgress)
                            .graphicsLayer {
                                translationX = (1f - itemProgress) * -16f
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = isExpanded) {
                                item.onClick()
                                onExpandedChange(false)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // --- Collapsed button (always visible, hidden when expanded) ---
        Box(
            modifier = Modifier
                .size(buttonSize)
                .align(Alignment.BottomStart)
                .alpha(if (isExpanded) 0f else 1f)
                .clip(Capsule()),
        ) {
            GlassPanel(
                backdrop = backdrop,
                style = GlassStyle.pill(isDark, surface),
                shape = Capsule(),
            ) {
                Box(
                    modifier = Modifier.matchParentSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "More options",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            // Tap target
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(enabled = !isExpanded) {
                        onExpandedChange(true)
                    }
            )
        }
    }
}
