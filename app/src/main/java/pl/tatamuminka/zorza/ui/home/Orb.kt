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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.tatamuminka.zorza.settings.AnimationVariant
import pl.tatamuminka.zorza.settings.AppSettings
import pl.tatamuminka.zorza.ui.anim.variantSpec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val TWO_PI = (2.0 * PI).toFloat()

/**
 * Breathing orb for the empty chat state. Pulsing glow, rotating dashed ring
 * and a spring bump when tapped.
 */
@Composable
fun Orb(
    settings: AppSettings,
    time: State<Float>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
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
        val center = center
        val r = size.minDimension / 2f
        val primary = scheme.primary
        val secondary = scheme.secondary
        val tertiary = scheme.tertiary

        if (settings.reduceMotion) {
            glow(center, r * 0.80f, primary.copy(alpha = 0.65f))
            glow(center, r * 0.30f, androidx.compose.ui.graphics.lerp(primary, Color.White, 0.5f).copy(alpha = 0.85f))
            return@Canvas
        }

        val pulse = 1f + 0.06f * sin(t * TWO_PI / 3.6f) + bump.value * 0.10f
        val ox = sin(t * TWO_PI / 7.3f) * r * 0.12f
        val oy = cos(t * TWO_PI / 6.1f) * r * 0.11f

        // Wide soft bloom behind everything.
        glow(center, r * 1.02f * pulse, primary.copy(alpha = 0.30f))
        // Main colour layers.
        glow(center + Offset(ox, oy), r * 0.86f * pulse, primary.copy(alpha = 0.85f))
        glow(center + Offset(-ox * 0.8f, -oy * 0.7f), r * 0.66f * pulse, secondary.copy(alpha = 0.60f))
        glow(center + Offset(oy * 0.6f, -ox * 0.6f), r * 0.50f * pulse, tertiary.copy(alpha = 0.55f))
        // Bright, almost white core for a vivid look.
        val core = androidx.compose.ui.graphics.lerp(primary, Color.White, 0.55f)
        glow(center + Offset(ox * 0.35f, oy * 0.35f), r * 0.26f * pulse, core.copy(alpha = 0.95f))

        val degreesPerSecond = when (settings.variant) {
            AnimationVariant.VIVID -> 22f
            AnimationVariant.FULL -> 14f
            AnimationVariant.SUBTLE -> 8f
        }
        rotate(t * degreesPerSecond) {
            drawCircle(
                color = primary.copy(alpha = 0.55f),
                radius = r * 0.94f * pulse,
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.42f, r * 0.28f)),
                ),
            )
        }
        rotate(-t * degreesPerSecond * 0.7f) {
            drawCircle(
                color = secondary.copy(alpha = 0.35f),
                radius = r * 0.82f * pulse,
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.16f, r * 0.22f)),
                ),
            )
        }
    }
}

private fun DrawScope.glow(center: Offset, radius: Float, color: Color) {
    if (radius <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(
            *arrayOf(
                0f to color,
                0.5f to color.copy(alpha = color.alpha * 0.55f),
                1f to Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}


/**
 * Small, vivid orb used as the "thinking" indicator: when a question is sent
 * the big orb appears to shrink into this one while waiting for the first token.
 */
@Composable
fun MiniOrb(
    settings: AppSettings,
    time: State<Float>,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
) {
    val scheme = MaterialTheme.colorScheme
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 2.8f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 260f),
        label = "miniOrbScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "miniOrbAlpha",
    )
    Canvas(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
    ) {
        val t = time.value
        val c = center
        val r = this.size.minDimension / 2f
        val primary = scheme.primary
        val secondary = scheme.secondary
        val tertiary = scheme.tertiary

        if (settings.reduceMotion) {
            glow(c, r * 0.85f, primary.copy(alpha = 0.75f))
            return@Canvas
        }

        val pulse = 1f + 0.08f * sin(t * TWO_PI / 2.8f)
        val ox = sin(t * TWO_PI / 5.1f) * r * 0.16f
        val oy = cos(t * TWO_PI / 4.3f) * r * 0.14f

        glow(c, r * 1.02f * pulse, primary.copy(alpha = 0.35f))
        glow(c + Offset(ox, oy), r * 0.86f * pulse, primary.copy(alpha = 0.90f))
        glow(c + Offset(-ox, -oy), r * 0.62f * pulse, secondary.copy(alpha = 0.60f))
        glow(c + Offset(oy * 0.5f, -ox * 0.5f), r * 0.44f * pulse, tertiary.copy(alpha = 0.50f))
        val core = lerp(primary, Color.White, 0.6f)
        glow(c + Offset(ox * 0.3f, oy * 0.3f), r * 0.24f * pulse, core.copy(alpha = 0.95f))

        rotate(t * 140f) {
            drawCircle(
                color = primary.copy(alpha = 0.55f),
                radius = r * 0.96f,
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.40f, r * 0.28f)),
                ),
            )
        }
    }
}
