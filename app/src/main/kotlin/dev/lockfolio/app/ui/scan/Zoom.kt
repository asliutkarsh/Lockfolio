package dev.lockfolio.app.ui.scan

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** How far a picture is enlarged, and which part of it is on the screen. [area] is the screen, and [picture] how wide it is for its height. */
@Stable
class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var area = IntSize.Zero
    var picture = 1f
    val isZoomed get() = scale > 1.01f

    /** The point at [fingers] stays under the fingers. */
    fun change(fingers: Offset, pan: Offset, factor: Float) {
        val new = (scale * factor).coerceIn(1f, MOST)
        val point = fingers - Offset(area.width / 2f, area.height / 2f)
        offset = inside(point - (point - offset) * (new / scale) + pan, new)
        scale = new
    }

    /** Leaves no empty space next to a picture that is larger than the screen, and keeps a smaller one in the middle. */
    private fun inside(offset: Offset, scale: Float): Offset {
        if (area.width == 0 || area.height == 0) return Offset.Zero
        val width = minOf(area.width.toFloat(), area.height * picture)
        val height = width / picture
        val x = ((width * scale - area.width) / 2).coerceAtLeast(0f)
        val y = ((height * scale - area.height) / 2).coerceAtLeast(0f)
        return Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
    }

    /** What a double tap does: closer to that point, or back to everything. */
    suspend fun toggle(point: Offset) {
        val target = if (isZoomed) 1f else DOUBLE_TAP
        animate(scale, target) { value, _ -> change(point, Offset.Zero, value / scale) }
    }

    companion object {
        const val MOST = 6f
        private const val DOUBLE_TAP = 2.5f
    }
}

fun Modifier.zoomed(zoom: Zoom) = graphicsLayer {
    scaleX = zoom.scale
    scaleY = zoom.scale
    translationX = zoom.offset.x
    translationY = zoom.offset.y
}

/** Two fingers enlarge, and one finger moves what is enlarged. Otherwise one finger is left to whatever turns the pages. */
fun Modifier.zoomable(zoom: Zoom, onTap: () -> Unit) = pointerInput(zoom) {
    coroutineScope { detectTapGestures(onTap = { onTap() }, onDoubleTap = { launch { zoom.toggle(it) } }) }
}.pointerInput(zoom) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } > 1 || zoom.isZoomed) {
                val fingers = event.calculateCentroid(useCurrent = false)
                if (fingers != Offset.Unspecified) zoom.change(fingers, event.calculatePan(), event.calculateZoom())
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}
