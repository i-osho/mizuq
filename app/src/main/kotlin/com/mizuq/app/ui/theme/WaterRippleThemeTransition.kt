package com.mizuq.app.ui.theme

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.hypot

/** Callback triggering a water-ripple reveal from [originInWindow] while executing [applyThemeChange]. */
typealias WaterRippleTrigger = (originInWindow: Offset, applyThemeChange: () -> Unit) -> Unit

val LocalWaterRippleTrigger = staticCompositionLocalOf<WaterRippleTrigger> { { _, apply -> apply() } }

/** Coordinates snapshot capture and expanding circular water-ripple reveal during theme switches. */
@Stable
class WaterRippleController(
    private val scope: CoroutineScope,
) {
    var snapshot: ImageBitmap? by mutableStateOf(null)
        private set

    var origin: Offset by mutableStateOf(Offset.Zero)
        private set

    var isAnimating: Boolean by mutableStateOf(false)
        private set

    val progress = Animatable(0f)

    fun trigger(
        window: Window,
        view: View,
        originInWindow: Offset,
        applyThemeChange: () -> Unit,
    ) {
        if (isAnimating || view.width <= 0 || view.height <= 0) {
            applyThemeChange()
            return
        }
        val captured = createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(
                window,
                captured,
                { status ->
                    if (status == PixelCopy.SUCCESS) {
                        origin = originInWindow
                        snapshot = captured.asImageBitmap()
                        isAnimating = true
                        applyThemeChange()
                        scope.launch {
                            progress.snapTo(0f)
                            progress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
                            )
                            snapshot = null
                            isAnimating = false
                            captured.recycle()
                        }
                    } else {
                        captured.recycle()
                        applyThemeChange()
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }.onFailure {
            captured.recycle()
            applyThemeChange()
        }
    }
}

/** Draws the previous theme snapshot clipped outside an expanding circle with subtle water-ripple rings. */
@Composable
fun WaterRippleOverlay(
    controller: WaterRippleController,
    rippleRingColor: Color,
    modifier: Modifier = Modifier,
) {
    val image = controller.snapshot ?: return
    val fraction = controller.progress.value
    val center = controller.origin

    Canvas(modifier = modifier.fillMaxSize()) {
        val maxRadius =
            maxOf(
                hypot(center.x, center.y),
                hypot(size.width - center.x, center.y),
                hypot(center.x, size.height - center.y),
                hypot(size.width - center.x, size.height - center.y),
            )
        val radius = maxRadius * fraction
        val clip =
            Path().apply {
                addOval(Rect(center = center, radius = radius))
            }
        clipPath(path = clip, clipOp = ClipOp.Difference) {
            drawImage(
                image = image,
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            )
        }
        val fade = (1f - fraction).coerceIn(0f, 1f)
        if (radius > 0f && fade > 0.01f) {
            drawCircle(
                color = rippleRingColor.copy(alpha = 0.36f * fade),
                radius = radius,
                center = center,
                style = Stroke(width = 3.dp.toPx()),
            )
            val trailingRadius = (radius - 28.dp.toPx()).coerceAtLeast(0f)
            if (trailingRadius > 0f) {
                drawCircle(
                    color = rippleRingColor.copy(alpha = 0.18f * fade),
                    radius = trailingRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
    }
}
