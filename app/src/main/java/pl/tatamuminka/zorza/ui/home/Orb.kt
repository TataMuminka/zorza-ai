package pl.tatamuminka.zorza.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.ui.anim.variantSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val TWO_PI = (2.0 * PI).toFloat()

// Soft glowing "gooey" blob colours (light cyan core -> blue edge), like a liquid orb.
private val BLOB_CORE = Color(0xFFEBF8FF)
private val BLOB_LIGHT = Color(0xFF9BE3FF)
private val BLOB_MID = Color(0xFF57B8FF)
private val BLOB_EDGE = Color(0xFF2F7BFF)
private val BLOB_GLOW = Color(0xFF3E8BFF)

/**
 * Breathing, slowly morphing blob for the empty chat state. Tapping makes it
 * bump with a spring.
 */
@Composable
fun Orb(
    settings: AppSettings,
    time: State<Float>,
    modifier: Modifier = Modifier,
) {
    val spec = variantSpec(settings.variant)
    val bump = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Canvas(
        modifier
            .size(spec.orbDp.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        scope.launch {
                            bump.snapTo(1f)
                            bump.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 220f))
                        }
                    },
                )
            },
    ) {
        val t = time.value
        val r = size.minDimension / 2f
        val scale = 1f + bump.value * 0.10f
        if (settings.reduceMotion) {
            drawGlowBlob(center, r * 0.86f * scale, 0f, speaking = false, wobble = 0f)
        } else {
            val breath = 1f + 0.035f * sin(t * TWO_PI / 4.6f)
            drawGlowBlob(center, r * 0.86f * scale * breath, t, speaking = false, wobble = 1f)
        }
    }
}

/**
 * Small orb used while the model is thinking and writing: it stays visible
 * during the whole answer and "emits" pulses while text is streaming.
 */
@Composable
fun MiniOrb(
    settings: AppSettings,
    time: State<Float>,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    speaking: Boolean = false,
    animated: Boolean = true,
    animateAppear: Boolean = true,
) {
    var appeared by remember { mutableStateOf(!animateAppear) }
    LaunchedEffect(Unit) { if (animateAppear) appeared = true }
    val appearScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 2.8f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 260f),
        label = "miniOrbScale",
    )
    val appearAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "miniOrbAlpha",
    )
    Canvas(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = appearScale
                scaleY = appearScale
                alpha = appearAlpha
            },
    ) {
        val t = time.value
        val r = this.size.minDimension / 2f
        if (settings.reduceMotion || !animated) {
            drawGlowBlob(center, r * 0.84f, 0f, speaking = false, wobble = 0f)
            return@Canvas
        }
        val pulse = if (speaking) 1f + 0.07f * sin(t * TWO_PI / 1.5f) else 1f + 0.05f * sin(t * TWO_PI / 3.2f)
        drawGlowBlob(
            center = center,
            radius = r * 0.84f * pulse,
            t = if (speaking) t * 2.1f else t,
            speaking = speaking,
            wobble = if (speaking) 1.25f else 1f,
        )
    }
}

/**
 * Draws the soft outer glow plus a wobbling liquid blob with a bright cyan core.
 * When [speaking] is true, faint rings expand outward to suggest emitted text.
 */
private fun DrawScope.drawGlowBlob(
    center: Offset,
    radius: Float,
    t: Float,
    speaking: Boolean,
    wobble: Float,
) {
    // Wide soft glow behind the blob.
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to BLOB_GLOW.copy(alpha = 0.42f),
                0.55f to BLOB_GLOW.copy(alpha = 0.20f),
                1f to Color.Transparent,
            ),
            center = center,
            radius = radius * 1.42f,
        ),
        radius = radius * 1.42f,
        center = center,
    )

    if (speaking) {
        // Expanding "emission" rings while the answer is being written.
        for (i in 0 until 2) {
            val phase = ((t * 0.55f) + i * 0.5f) % 1f
            val ringRadius = radius * (1.0f + phase * 0.85f)
            drawCircle(
                color = BLOB_LIGHT.copy(alpha = (1f - phase) * 0.30f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = if (i == 0) 1.6.dp.toPx() else 1.dp.toPx()),
            )
        }
    }

    val path = blobPath(center, radius, t, wobble)
    clipPath(path) {
        drawPath(
            path = path,
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to BLOB_CORE,
                    0.30f to BLOB_LIGHT,
                    0.68f to BLOB_MID,
                    0.92f to BLOB_EDGE,
                    1.0f to BLOB_EDGE,
                ),
                center = Offset(center.x - radius * 0.18f, center.y - radius * 0.22f),
                radius = radius * 1.25f,
            ),
        )
        // Soft bottom-right shading for depth.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(BLOB_EDGE.copy(alpha = 0.35f), Color.Transparent),
                center = Offset(center.x + radius * 0.45f, center.y + radius * 0.55f),
                radius = radius * 1.1f,
            ),
            radius = radius * 1.1f,
            center = Offset(center.x + radius * 0.45f, center.y + radius * 0.55f),
        )
        // Glossy highlight in the upper-left part.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(center.x - radius * 0.32f, center.y - radius * 0.36f),
                radius = radius * 0.55f,
            ),
            radius = radius * 0.55f,
            center = Offset(center.x - radius * 0.32f, center.y - radius * 0.36f),
        )
    }
}

private fun blobPath(center: Offset, radius: Float, t: Float, wobble: Float): Path {
    val steps = 72
    val path = Path()
    for (i in 0..steps) {
        val a = (i / steps.toFloat()) * TWO_PI
        val wave = if (wobble == 0f) {
            0f
        } else {
            wobble * (
                0.055f * sin(3f * a + t * 1.05f) +
                    0.040f * sin(5f * a - t * 0.78f + 1.3f) +
                    0.028f * sin(2f * a + t * 0.55f + 0.7f)
                )
        }
        val rr = radius * (1f + wave)
        val x = center.x + cos(a) * rr
        val y = center.y + sin(a) * rr
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}
