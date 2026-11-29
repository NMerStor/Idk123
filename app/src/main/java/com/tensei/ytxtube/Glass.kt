package com.tensei.ytxtube

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Chess Assistant: the "liquid glass" renderer of the original YTXTube was removed.
 * Everything that used to be glass is now a plain, opaque surface in the cyan theme.
 * The names below are kept so that the (large) rest of the UI code compiles unchanged,
 * but nothing records, blurs or refracts a backdrop any more, which is much cheaper.
 */

/** Placeholder for the old backdrop type. It carries no data and costs nothing. */
interface Backdrop

private object EmptyBackdrop : Backdrop

@Composable
fun rememberLayerBackdrop(): Backdrop = EmptyBackdrop

@Composable
fun rememberCombinedBackdrop(first: Backdrop, second: Backdrop): Backdrop = EmptyBackdrop

@Suppress("UNUSED_PARAMETER")
fun Modifier.layerBackdrop(backdrop: Backdrop): Modifier = this

object GlassQuality {
    /** Always false: no translucent / shader surfaces anywhere. */
    val effectsSupported: Boolean get() = false
    fun init(context: android.content.Context) = Unit
    fun setEnabled(enabled: Boolean) = Unit
}

object GlassSettings {
    val enabled: Boolean get() = false
    fun init(context: android.content.Context) = Unit
    fun updateEnabled(value: Boolean) = Unit
}

@Composable
@Suppress("UNUSED_PARAMETER")
fun glassFill(alpha: Float = 1f): Color = MaterialTheme.colorScheme.surfaceContainerHigh

/** Opaque fill for controls drawn on top of video (they keep white icons). */
@Composable
@Suppress("UNUSED_PARAMETER")
fun glassOverlayFill(alpha: Float = 1f): Color = Color(0xFF14232A)

val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Immutable
data class GlassSpec(
    val shape: Shape,
    val tint: Color,
    val blur: Dp,
    val refractionHeight: Dp,
    val refractionAmount: Dp,
)

@Composable
@Suppress("UNUSED_PARAMETER")
fun glassSpec(
    shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
    tint: Color = glassFill(),
    blur: Dp = 18.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 22.dp,
): GlassSpec = GlassSpec(shape, tint.copy(alpha = 1f), blur, refractionHeight, refractionAmount)

@Suppress("UNUSED_PARAMETER")
fun Modifier.liquidGlass(backdrop: Backdrop, spec: GlassSpec): Modifier =
    this.clip(spec.shape).background(spec.tint)
