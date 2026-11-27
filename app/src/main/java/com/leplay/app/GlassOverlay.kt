package com.leplay.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.kyant.backdrop.Backdrop

/**
 * The overlay portal (0.1.7-test2), the LeDocs pattern: floating UI that must
 * refract the real screen (dialogs, menus, toasts) cannot live inside the
 * layer it samples, and platform windows (Dialog, ModalBottomSheet) can never
 * sample the activity backdrop at all. Portal content is therefore registered
 * from anywhere in the tree and composed once, in a layer above everything,
 * where LocalGlassBackdrop is the combined page + player backdrop.
 *
 * While any portal entry is open (or a freeze hold is taken by an in-tree
 * overlay), the root freezes the page scene into a single offscreen texture,
 * so the scene below stops redrawing and re-blurring on every frame of the
 * overlay's life.
 */
class LePlayOverlayHost {
    internal val entries = mutableStateListOf<OverlayEntry>()
    private var freezeHolds by mutableIntStateOf(0)

    /** True while the scene below must stay frozen as one texture. */
    val overlayActive: Boolean get() = entries.isNotEmpty() || freezeHolds > 0

    internal fun register(entry: OverlayEntry) {
        entries.removeAll { it.key === entry.key }
        entries.add(entry)
    }

    internal fun unregister(key: Any) {
        entries.removeAll { it.key === key }
    }

    internal fun holdFreeze() {
        freezeHolds++
    }

    internal fun releaseFreeze() {
        if (freezeHolds > 0) freezeHolds--
    }
}

internal class OverlayEntry(
    val key: Any,
    val content: @Composable BoxScope.() -> Unit,
)

val LocalLePlayOverlayHost = staticCompositionLocalOf<LePlayOverlayHost?> { null }

/**
 * Registers [content] into the root overlay layer for as long as this
 * composable is in the tree. Draws nothing at the call site.
 */
@Composable
fun OverlayPortal(content: @Composable BoxScope.() -> Unit) {
    val host = LocalLePlayOverlayHost.current ?: return
    val latest by rememberUpdatedState(content)
    val key = androidx.compose.runtime.remember { Any() }
    DisposableEffect(host, key) {
        host.register(OverlayEntry(key) { latest() })
        onDispose { host.unregister(key) }
    }
}

/**
 * Holds the scene freeze for as long as the calling overlay is composed.
 * For in-tree overlays that already draw real glass (the player sheets, the
 * update prompt) and do not need the portal itself.
 */
@Composable
fun OverlayFreezeEffect() {
    val host = LocalLePlayOverlayHost.current ?: return
    DisposableEffect(host) {
        host.holdFreeze()
        onDispose { host.releaseFreeze() }
    }
}

/** Renders every registered portal entry above the whole app. */
@Composable
fun OverlayLayer(host: LePlayOverlayHost, backdrop: Backdrop, modifier: Modifier = Modifier) {
    if (host.entries.isEmpty()) return
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        Box(modifier.fillMaxSize()) {
            host.entries.forEach { entry ->
                key(entry.key) { entry.content(this) }
            }
        }
    }
}
