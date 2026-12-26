package pl.tatamuminka.klientai.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.delay
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.ui.anim.variantSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val TWO_PI = (2.0 * PI).toFloat()
private val BLOB_BASE_X = floatArrayOf(-30f, 32f, -22f, 26f, 0f)
private val BLOB_BASE_Y = floatArrayOf(-26f, -18f, 30f, 28f, 0f)

/**
 * Slow, blurred colour blobs behind the whole screen ("aurora").
 * Colours follow the active colour scheme, so Material You and palette
 * changes are reflected automatically. Drawn entirely in a draw lambda:
 * reading [time] there only invalidates drawing, not composition.
 */
@Composable
fun AuroraBackground(
    settings: AppSettings,
    time: State<Float>,
    scroll: () -> Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val spec = variantSpec(settings.variant)
    val colorA = scheme.primary
    val colorB = scheme.secondary
    val colorC = scheme.tertiary
    val colors = listOf(colorA, colorB, colorC, colorA, colorB)
    val softnessNorm = ((settings.softness.coerceIn(40f, 140f) - 40f) / 100f)
    val baseAlpha = ((if (dark) spec.darkOpacity else spec.lightOpacity) * settings.intensity).coerceIn(0f, 1f)
    val midStop = 0.62f - 0.30f * softnessNorm
    val blobCount = spec.blobCount
    val sizes = spec.sizes
    val spread = spec.spread

    Canvas(modifier) {
        val t = time.value
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val scrollPx = scroll()
        for (i in 0 until blobCount) {
            val period = 38f + i * 11f
            val phase = i * 1.7f
            val ampX = 26f + (i % 2) * 12f
            val ampY = 22f + (i % 3) * 8f
            val baseX = BLOB_BASE_X[i % BLOB_BASE_X.size]
            val baseY = BLOB_BASE_Y[i % BLOB_BASE_Y.size]

            val x = baseX + sin(t * TWO_PI / period + phase) * ampX * spread
            val y = baseY + cos(t * TWO_PI / (period * 1.27f) + phase) * ampY * spread
            val scale = 1f + 0.07f * sin(t * TWO_PI / (period * 0.8f) + phase * 2f)

            val cx = w / 2f + x / 100f * w
            val cy = h / 2f + y / 100f * h + scrollPx * 0.06f * (if (i % 2 == 1) 1f else 0.6f)
            val radius = sizes[i % sizes.size] * w * 0.78f * scale / 2f
            val color = colors[i % colors.size]

            drawCircle(
                brush = Brush.radialGradient(
                    *arrayOf(
                        0f to color.copy(alpha = baseAlpha),
                        midStop to color.copy(alpha = baseAlpha * 0.45f),
                        1f to Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
        }
    }
}

// Kept for callers that want to await a frame before starting entrance motion.
internal suspend fun awaitNextFrame() = delay(16L)
