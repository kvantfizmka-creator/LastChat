package me.rerere.rikkahub.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule

// ============================================================================
// GlassTopBar — 2+1 top bar (search / new-chat / overflow) with a search island
//
// Left  : hamburger + context ring  (injected as [leading])
// Right : [ search ][ + ] [ ⋮ ]
//
// The search button expands into a field ("island") using the exact FlClash
// search-island physics ported into [GlassSearchMove] (GlassSpring.kt):
//   - open  : spring stiffness=390 ratio=0.75, the field grows out of the button
//   - close : the icon "sucks into the pill" (slot collapse + swell + blur-out),
//             the replacement icon re-emerges from blur
//
// [onSearchQuery] is a callback so ChatPage wires it to the real
// conversation-search mechanism (the same one ChatDrawer uses).
//
// This is the BASE layer. The concrete LastChat icons/actions (hamburger,
// context ring, real new-chat / overflow) are injected as slots.
// ============================================================================

@Composable
fun GlassTopBar(
    backdrop: Backdrop,
    leading: @Composable (Modifier) -> Unit,
    onNewChat: () -> Unit,
    onOverflow: () -> Unit,
    onSearchQuery: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    searchPlaceholder: String = "Поиск",
) {
    val isDark = isSystemInDarkTheme()
    val surface = MaterialTheme.colorScheme.surface

    GlassBar(
        backdrop = backdrop,
        style = GlassStyle.regular(isDark, surface),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = Capsule(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: hamburger + context ring (injected)
            leading(Modifier)

            Spacer(Modifier.weight(1f))

            // Right: search island + [+] + [⋮]
            GlassSearchIsland(
                backdrop = backdrop,
                onNewChat = onNewChat,
                onOverflow = onOverflow,
                onSearchQuery = onSearchQuery,
                placeholder = searchPlaceholder,
                isDark = isDark,
                surface = surface,
            )
        }
    }
}

// ----------------------------------------------------------------------------
// Search island
// ----------------------------------------------------------------------------

@Composable
private fun GlassSearchIsland(
    backdrop: Backdrop,
    onNewChat: () -> Unit,
    onOverflow: () -> Unit,
    onSearchQuery: (String) -> Unit,
    placeholder: String,
    isDark: Boolean,
    surface: Color,
) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }

    // Island motion (drives the open/close transition)
    val motionTime = remember { mutableFloatStateOf(0f) }
    var motionMove by remember {
        mutableStateOf(GlassSearchMove(opens = false, from = GlassFrameState.closed))
    }
    var motionRunning by remember { mutableStateOf(false) }

    // Per-frame ticker: advances motionTime while the animation is active
    LaunchedEffect(motionRunning) {
        if (!motionRunning) return@LaunchedEffect
        var lastNanos = System.nanoTime()
        while (motionRunning) {
            withFrameNanos { frameNanos ->
                val dt = ((frameNanos - lastNanos) / 1_000_000.0).toFloat()
                lastNanos = frameNanos
                motionTime.value = (motionTime.value + dt).coerceAtMost(2f)
            }
            if (motionMove.isDoneAt(motionTime.value.toDouble())) {
                motionTime.value = 0f
                motionRunning = false
            }
        }
    }

    // Trigger the motion when [searching] changes
    LaunchedEffect(searching) {
        // When opening: from=closed to open. When closing: from=open to closed.
        motionMove = GlassSearchMove(
            opens = searching,
            returns = SearchReturn.group,
            from = if (searching) GlassFrameState.closed else GlassFrameState.open,
            spring = if (searching) GlassSprings.searchOpen else GlassSprings.searchClose,
            delay = if (searching) 0.05 else 0.04,
        )
        motionTime.value = 0f
        motionRunning = true
    }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(searching) {
        if (searching) focusRequester.requestFocus() else focusManager.clearFocus()
    }

    // Current frame (read every recomposition while animating)
    val frame = motionMove.at(motionTime.value.toDouble())

    Row(
        modifier = Modifier.height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // --- Search field / button ---
        if (searching) {
            BasicTextField(
                value = query,
                onValueChange = {
                    query = it
                    onSearchQuery(it)
                },
                placeholder = {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        searching = false
                        focusManager.clearFocus()
                    },
                ),
                modifier = Modifier
                    .width(240.dp)
                    .height(40.dp)
                    .focusRequester(focusRequester)
                    .alpha(frame.fieldOpacity),
            )
        } else {
            GlassIconButton(
                backdrop = backdrop,
                onClick = { searching = true },
                isDark = isDark,
                surface = surface,
                contentDescription = "Search",
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(Modifier.width(6.dp))

        GlassIconButton(
            backdrop = backdrop,
            onClick = { onNewChat() },
            isDark = isDark,
            surface = surface,
            contentDescription = "New chat",
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        Spacer(Modifier.width(6.dp))

        GlassIconButton(
            backdrop = backdrop,
            onClick = { onOverflow() },
            isDark = isDark,
            surface = surface,
            contentDescription = "More",
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

// --- A glassy icon button ---------------------------------------------------

@Composable
fun GlassIconButton(
    backdrop: Backdrop,
    onClick: () -> Unit,
    isDark: Boolean,
    surface: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    shape: Shape = Capsule(),
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(shape)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(2.dp.toPx())
                    if (isGlassLensSupported) lens(8.dp.toPx(), 16.dp.toPx())
                },
                onDrawSurface = {
                    drawRect(surface.copy(alpha = if (isDark) 0.48f else 0.3f))
                },
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
