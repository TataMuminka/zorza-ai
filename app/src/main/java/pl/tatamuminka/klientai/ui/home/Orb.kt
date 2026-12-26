package pl.tatamuminka.klientai.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.tatamuminka.klientai.settings.AnimationVariant
import pl.tatamuminka.klientai.settings.AppSettings
import pl.tatamuminka.klientai.ui.anim.variantSpec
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
            glow(center, r * 0.80f, primary.copy(alpha = 0.45f))
            return@Canvas
        }

        val pulse = 1f + 0.045f * sin(t * TWO_PI / 4.2f) + bump.value * 0.08f
        val ox = sin(t * TWO_PI / 7.3f) * r * 0.11f
        val oy = cos(t * TWO_PI / 6.1f) * r * 0.10f

        glow(center + Offset(ox, oy), r * 0.80f * pulse, primary.copy(alpha = 0.55f))
        glow(center + Offset(-ox * 0.8f, -oy * 0.7f), r * 0.64f * pulse, secondary.copy(alpha = 0.40f))
        glow(center + Offset(oy * 0.6f, -ox * 0.6f), r * 0.48f * pulse, tertiary.copy(alpha = 0.34f))

        val degreesPerSecond = if (settings.variant == AnimationVariant.VIVID) 16f else 9f
        rotate(t * degreesPerSecond) {
            drawCircle(
                color = primary.copy(alpha = 0.22f),
                radius = r * 0.90f * pulse,
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.42f, r * 0.30f)),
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
                0.55f to color.copy(alpha = color.alpha * 0.45f),
                1f to Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}
