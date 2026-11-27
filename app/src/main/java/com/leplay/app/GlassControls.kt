package com.leplay.app

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.shapes.Capsule
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Glass-native controls (0.1.7-test2), ported from the LeDocs glass kit:
 * a toggle and a slider whose thumbs are opaque at rest and turn into
 * refracting lenses while held, riding a damped drag spring with velocity
 * squash-and-stretch (after LiquidTracker by Donny Yale, MIT). With Liquid
 * Glass off both controls resolve to the plain Material Switch and Slider,
 * keeping the single-switch rule: glass off means zero glass anywhere.
 */

/** Watches a press and its drag without consuming them, so the control under it still gets the click. */
private suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)
        onDragStart(down)
        onDrag(initialDown, Offset.Zero)
        val up = drag(initialDown.id) { onDrag(it, it.positionChange()) }
        if (up == null) onDragCancel() else onDragEnd(up)
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    if (currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(pointerId: PointerId): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (change.changedToUpIgnoreConsumed()) {
            val other = event.changes.fastFirstOrNull { it.pressed } ?: return change
            pointer = other.id
        } else if (change.previousPosition != change.position) {
            return change
        }
    }
}

/**
 * Velocity squash-and-stretch, after LiquidTracker in AndroidLiquidGlassView
 * by Donny Yale (QmDeve, MIT): stretches along the direction of travel and
 * squashes across it, then relaxes.
 */
@Stable
private class LiquidStretchState internal constructor(
    private val scope: CoroutineScope,
    private val stretchFactor: Float,
    private val minScale: Float,
    private val maxScale: Float,
    private val settleDelayMs: Long,
) {
    private val spec get() = spring<Float>(0.35f, 180f, 0.0005f)
    private val sx = Animatable(1f, 0.0005f)
    private val sy = Animatable(1f, 0.0005f)
    private var lastX = Float.NaN
    private var lastY = 0f
    private var lastT = 0L
    private var settleJob: Job? = null

    val scaleX: Float get() = sx.value
    val scaleY: Float get() = sy.value

    fun onPositionSample(x: Float, y: Float = 0f) {
        val t = SystemClock.uptimeMillis()
        if (lastX.isNaN()) {
            lastX = x; lastY = y; lastT = t
            return
        }
        val dt = t - lastT
        if (dt <= 0L) return
        if (dt > 100L) {
            lastX = x; lastY = y; lastT = t
            return
        }
        onVelocity((x - lastX) / dt, (y - lastY) / dt)
        lastX = x; lastY = y; lastT = t
    }

    private fun onVelocity(vx: Float, vy: Float) {
        val ax = abs(vx)
        val ay = abs(vy)
        val k = stretchFactor
        val (tx, ty) = if (ax >= ay) (1f + ax * k) to (1f - ax * k * 0.5f)
        else (1f - ay * k * 0.5f) to (1f + ay * k)
        animateTo(tx.coerceIn(minScale, maxScale), ty.coerceIn(minScale, maxScale))
        settleJob?.cancel()
        settleJob = scope.launch {
            delay(settleDelayMs)
            settle()
        }
    }

    private fun settle() {
        lastX = Float.NaN
        animateTo(1f, 1f)
    }

    private fun animateTo(x: Float, y: Float) {
        scope.launch { sx.animateTo(x, spec) }
        scope.launch { sy.animateTo(y, spec) }
    }
}

@Composable
private fun rememberLiquidStretchState(
    stretchFactor: Float = 0.5f,
    minScale: Float = 0.6f,
    maxScale: Float = 1.4f,
    settleDelayMs: Long = 200L,
): LiquidStretchState {
    val scope = rememberCoroutineScope()
    return remember(scope, stretchFactor, minScale, maxScale, settleDelayMs) {
        LiquidStretchState(scope, stretchFactor, minScale, maxScale, settleDelayMs)
    }
}

private fun Modifier.liquidStretch(state: LiquidStretchState): Modifier = graphicsLayer {
    scaleX = state.scaleX
    scaleY = state.scaleY
}

/**
 * A value a finger drags (a thumb): it follows on a stiff spring, the thumb
 * swells while held, and its velocity is tracked so it can stretch along its
 * travel.
 */
private class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    initialValue: Float,
    val valueRange: ClosedRange<Float>,
    private val visibilityThreshold: Float,
    private val initialScale: Float,
    private val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: androidx.compose.ui.unit.IntSize, dragAmount: Offset) -> Unit,
) {
    private val valueSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocitySpec get() = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressSpec = spring(1f, 1000f, 0.001f)
    private val scaleXSpec get() = spring(0.6f, 250f, 0.001f)
    private val scaleYSpec get() = spring(0.7f, 250f, 0.001f)

    private val valueAnim = Animatable(initialValue, visibilityThreshold)
    private val velocityAnim = Animatable(0f, 5f)
    private val pressAnim = Animatable(0f, 0.001f)
    private val scaleXAnim = Animatable(initialScale, 0.001f)
    private val scaleYAnim = Animatable(initialScale, 0.001f)
    private val mutex = MutatorMutex()
    private val tracker = VelocityTracker()

    val value: Float get() = valueAnim.value
    val progress: Float get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    val targetValue: Float get() = valueAnim.targetValue
    val pressProgress: Float get() = pressAnim.value
    val scaleX: Float get() = scaleXAnim.value
    val scaleY: Float get() = scaleYAnim.value
    val velocity: Float get() = velocityAnim.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down -> onDragStarted(down.position); press() },
            onDragEnd = { onDragStopped(); release() },
            onDragCancel = { onDragStopped(); release() },
        ) { _, dragAmount -> onDrag(size, dragAmount) }
    }

    fun press() {
        tracker.resetTracking()
        animationScope.launch {
            launch { pressAnim.animateTo(1f, pressSpec) }
            launch { scaleXAnim.animateTo(pressedScale, scaleXSpec) }
            launch { scaleYAnim.animateTo(pressedScale, scaleYSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitFrame()
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnim.value }.filter { abs(it - valueAnim.targetValue) < threshold }.first()
            }
            launch { pressAnim.animateTo(0f, pressSpec) }
            launch { scaleXAnim.animateTo(initialScale, scaleXSpec) }
            launch { scaleYAnim.animateTo(initialScale, scaleYSpec) }
        }
    }

    fun updateValue(value: Float) {
        val target = value.coerceIn(valueRange)
        animationScope.launch { valueAnim.animateTo(target, valueSpec) { updateVelocity() } }
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutex.mutate {
                press()
                val target = value.coerceIn(valueRange)
                launch { valueAnim.animateTo(target, valueSpec) }
                if (velocity != 0f) launch { velocityAnim.animateTo(0f, velocitySpec) }
                release()
            }
        }
    }

    private fun updateVelocity() {
        tracker.addPosition(System.currentTimeMillis(), Offset(value, 0f))
        val v = tracker.calculateVelocity().x / (valueRange.endInclusive - valueRange.start)
        animationScope.launch { velocityAnim.animateTo(v, velocitySpec) }
    }
}

/** The thumb both controls share: an opaque white capsule at rest, a refracting lens while held. */
@Composable
private fun Modifier.thumb(
    drag: DampedDragAnimation,
    track: LayerBackdrop,
    lensHeight: Float,
    lensAmount: Float,
    trackScale: Float,
): Modifier {
    val backdrop = LocalGlassBackdrop.current ?: emptyBackdrop()
    return drawBackdrop(
        backdrop = rememberCombinedBackdrop(
            backdrop,
            rememberBackdrop(track) { draw ->
                val p = drag.pressProgress
                scale(lerp(2f / 3f, trackScale, p), lerp(0f, trackScale, p)) { draw() }
            },
        ),
        shape = { Capsule() },
        effects = {
            val p = drag.pressProgress
            if (p > 0f) blur(8f.dp.toPx() * (1f - p))
            lens(
                lensHeight.dp.toPx() * p, lensAmount.dp.toPx() * p,
                chromaticAberration = true,
            )
        },
        highlight = {
            val p = drag.pressProgress
            if (p <= 0f) null
            else Highlight.Ambient.copy(
                width = Highlight.Ambient.width / 1.5f,
                blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                alpha = p,
            )
        },
        shadow = null,
        innerShadow = {
            val p = drag.pressProgress
            if (p <= 0f) null else InnerShadow(radius = 4f.dp * p, alpha = p)
        },
        // covered by the white surface at rest: don't record or blur what nobody can see
        onDrawBackdrop = { draw -> if (drag.pressProgress > 0f) draw() },
        layerBlock = {
            scaleX = drag.scaleX
            scaleY = drag.scaleY
        },
        onDrawSurface = { drawRect(Color.White.copy(alpha = 1f - drag.pressProgress)) },
    )
}

/** A glass switch: drag or tap, the thumb turns to glass under the finger. */
@Composable
fun GlassToggle(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Color.Unspecified,
) {
    val c = MaterialTheme.colorScheme
    if (!GlassQuality.effectsSupported) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            modifier = modifier,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onPrimary,
                checkedTrackColor = c.primary,
                uncheckedThumbColor = c.onSurfaceVariant,
                uncheckedTrackColor = c.surfaceContainerHighest,
            ),
        )
        return
    }
    val resolvedAccent = if (accent.isSpecified) accent else c.primary
    val trackColor = if (isSystemInDarkTheme()) Color(0xFF787880).copy(0.36f) else Color(0xFF787878).copy(0.2f)
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val haptics = LocalHapticFeedback.current
    val dragWidth = with(density) { 20f.dp.toPx() }
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onChange)
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val drag = remember(scope) {
        DampedDragAnimation(
            scope, fraction, 0f..1f, 0.001f, 1f, 1.5f,
            onDragStarted = {},
            onDragStopped = {
                fraction = if (didDrag) (if (targetValue >= 0.5f) 1f else 0f) else (if (current) 0f else 1f)
                didDrag = false
                if ((fraction == 1f) != current) {
                    haptics.performHapticFeedback(
                        if (fraction == 1f) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
                    )
                    change(fraction == 1f)
                }
            },
            onDrag = { _, d ->
                if (!didDrag) didDrag = d.x != 0f
                val delta = d.x / dragWidth
                fraction = (if (isLtr) fraction + delta else fraction - delta).fastCoerceIn(0f, 1f)
            },
        )
    }
    LaunchedEffect(drag) { snapshotFlow { fraction }.collectLatest { drag.updateValue(it) } }
    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (target != fraction) {
            fraction = target
            drag.animateToValue(target)
        }
    }
    val trackLayer = rememberLayerBackdrop()
    val stretch = rememberLiquidStretchState(stretchFactor = 0.4f, minScale = 0.85f, maxScale = 1.2f)
    LaunchedEffect(drag, stretch) { snapshotFlow { drag.value }.collect { stretch.onPositionSample(it * dragWidth) } }
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clip(Capsule())
            .then(if (enabled) drag.modifier else Modifier)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(current)
                if (enabled) onClick { change(!current); true }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.layerBackdrop(trackLayer).clip(Capsule())
                .drawBehind { drawRect(lerp(trackColor, resolvedAccent, drag.value)) }
                .size(64.dp, 28.dp),
        )
        Box(
            Modifier
                .graphicsLayer {
                    val pad = 2f.dp.toPx()
                    translationX = if (isLtr) lerp(pad, pad + dragWidth, drag.value)
                    else lerp(-pad, -(pad + dragWidth), drag.value)
                }
                .liquidStretch(stretch)
                .thumb(drag, trackLayer, 5f, 10f, 0.75f)
                .size(40.dp, 24.dp),
        )
    }
}

/** A glass slider: the accent fill follows the thumb, which turns to glass while held. */
@Composable
fun GlassSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    accent: Color = Color.Unspecified,
    onChangeFinished: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    if (!GlassQuality.effectsSupported) {
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onChangeFinished,
            valueRange = range,
            modifier = modifier,
            colors = SliderDefaults.colors(
                thumbColor = c.onSurface,
                activeTrackColor = c.onSurface,
                inactiveTrackColor = c.surfaceContainerHighest,
            ),
        )
        return
    }
    val resolvedAccent = if (accent.isSpecified) accent else c.primary
    val trackColor = if (isSystemInDarkTheme()) Color(0xFF787880).copy(0.36f) else Color(0xFF787878).copy(0.2f)
    val trackLayer = rememberLayerBackdrop()
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        val width = constraints.maxWidth.coerceAtLeast(1)
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val scope = rememberCoroutineScope()
        val current = value.coerceIn(range.start, range.endInclusive)
        val change by rememberUpdatedState(onChange)
        val finished by rememberUpdatedState(onChangeFinished)
        var dragging by remember { mutableStateOf(false) }
        val drag = remember(scope, isLtr, width, range.start, range.endInclusive) {
            DampedDragAnimation(
                scope, current, range, 0.001f, 1f, 1.5f,
                onDragStarted = { dragging = true },
                onDragStopped = { dragging = false; finished?.invoke() },
                onDrag = { _, d ->
                    val delta = (range.endInclusive - range.start) * (d.x / width.toFloat())
                    if (delta != 0f) {
                        val next = (if (isLtr) targetValue + delta else targetValue - delta)
                            .coerceIn(range.start, range.endInclusive)
                        updateValue(next)
                        change(next)
                    }
                },
            )
        }
        val stretch = rememberLiquidStretchState(stretchFactor = 0.4f, minScale = 0.85f, maxScale = 1.2f)
        LaunchedEffect(drag, stretch, width) {
            snapshotFlow { drag.progress }.collect { stretch.onPositionSample(it * width) }
        }
        LaunchedEffect(current, dragging, drag) {
            if (!dragging && abs(drag.targetValue - current) > 0.001f) drag.updateValue(current)
        }
        Box(Modifier.layerBackdrop(trackLayer)) {
            Box(
                Modifier.clip(Capsule()).background(trackColor)
                    .pointerInput(width, isLtr, range.start, range.endInclusive) {
                        detectTapGestures { p ->
                            val delta = (range.endInclusive - range.start) * (p.x / width.toFloat())
                            val target = (if (isLtr) range.start + delta else range.endInclusive - delta)
                                .coerceIn(range.start, range.endInclusive)
                            drag.animateToValue(target)
                            change(target)
                            finished?.invoke()
                        }
                    }
                    .height(6.dp).fillMaxWidth(),
            )
            Box(
                Modifier.clip(Capsule()).background(resolvedAccent).height(6.dp).layout { m, cons ->
                    val p = m.measure(cons)
                    layout((cons.maxWidth * drag.progress).fastRoundToInt(), p.height) { p.place(0, 0) }
                },
            )
        }
        Box(
            Modifier
                .graphicsLayer {
                    translationX = (-size.width / 2f + width * drag.progress)
                        .fastCoerceIn(-size.width / 4f, width - size.width * 3f / 4f) * if (isLtr) 1f else -1f
                }
                .then(drag.modifier)
                .liquidStretch(stretch)
                .thumb(drag, trackLayer, 10f, 14f, 1f)
                .size(40.dp, 24.dp),
        )
    }
}
