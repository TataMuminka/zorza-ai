package pl.tatamuminka.klientai.ui.anim

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import pl.tatamuminka.klientai.settings.AnimationVariant

data class VariantSpec(
    val blobCount: Int,
    val lightOpacity: Float,
    val darkOpacity: Float,
    val defaultSoftness: Float,
    val speedBase: Float,
    val orbDp: Int,
    val sizes: List<Float>,
    val spread: Float,
)

val VariantSpecs: Map<AnimationVariant, VariantSpec> = mapOf(
    AnimationVariant.SUBTLE to VariantSpec(
        blobCount = 3,
        lightOpacity = 0.13f,
        darkOpacity = 0.16f,
        defaultSoftness = 115f,
        speedBase = 0.55f,
        orbDp = 132,
        sizes = listOf(0.80f, 0.60f, 0.52f),
        spread = 1.15f,
    ),
    AnimationVariant.FULL to VariantSpec(
        blobCount = 4,
        lightOpacity = 0.24f,
        darkOpacity = 0.34f,
        defaultSoftness = 90f,
        speedBase = 1.0f,
        orbDp = 158,
        sizes = listOf(0.95f, 0.72f, 0.60f, 0.50f),
        spread = 1.30f,
    ),
    AnimationVariant.VIVID to VariantSpec(
        blobCount = 5,
        lightOpacity = 0.36f,
        darkOpacity = 0.52f,
        defaultSoftness = 72f,
        speedBase = 1.5f,
        orbDp = 176,
        sizes = listOf(1.05f, 0.82f, 0.68f, 0.58f, 0.48f),
        spread = 1.50f,
    ),
)

fun variantSpec(variant: AnimationVariant): VariantSpec = VariantSpecs.getValue(variant)

/**
 * True when motion may run: the app is resumed, system animations are enabled
 * and the user has not turned motion off in the app settings.
 */
@Composable
fun rememberMotionActive(reduceMotion: Boolean): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = lifecycleOwner.lifecycle.currentStateAsState()
    val resumed = state.value.isAtLeast(Lifecycle.State.RESUMED)
    return !reduceMotion && ValueAnimator.areAnimatorsEnabled() && resumed
}

/**
 * Shared animation clock. Advances only while [running] is true and emits at
 * most ~30 updates per second, which keeps the ambient background cheap.
 */
@Composable
fun rememberMotionTime(speed: Float, speedBase: Float, running: Boolean): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(speed, speedBase, running) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        var accumulated = 0f
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - last) / 1_000_000_000f
            last = now
            accumulated += dt * speed * speedBase
            if (accumulated >= MIN_FRAME_SECONDS) {
                time.floatValue += accumulated
                accumulated = 0f
            }
        }
    }
    return time
}

private const val MIN_FRAME_SECONDS = 0.0333f
