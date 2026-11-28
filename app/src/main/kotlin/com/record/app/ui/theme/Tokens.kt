package com.record.app.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Single source of truth for spacing, radii, component sizes, elevations, and motion.
 * All spacing lies strictly on the 4dp grid; radii follow the app's shape scale.
 */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

object Radius {
    val none = 0.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 28.dp
}

object Size {
    val divider = 1.dp
    val border = 1.dp
    val borderMedium = 1.5.dp
    val borderThick = 2.dp
    val touchTarget = 48.dp
    val icon = 24.dp
    val iconSmall = 18.dp
    val iconTiny = 16.dp
    val iconHero = 48.dp
    val buttonMinHeight = 48.dp
    val primaryCtaMinHeight = 56.dp
    val textFieldMinHeight = 56.dp
    val topBarMinHeight = 64.dp
    val listRowMinHeight = 64.dp
    val avatarSmall = 36.dp
    val avatarMedium = 44.dp
    val avatarLarge = 48.dp
    val statusBadge = 24.dp
    val statusBadgeLarge = 64.dp
    val progressRing = 168.dp
    val progressStroke = 12.dp
    val cameraShutter = 80.dp
    val cameraShutterInner = 64.dp
    val cameraShutterBorder = 4.dp
    val cameraThumbLatest = 68.dp
    val cameraThumb = 52.dp
    val cameraFocusRing = 64.dp
    val gridMinCell = 104.dp
    val skeletonCircle = 44.dp
    val skeletonLineHeight = 16.dp
    val pickerSheetMaxHeight = 540.dp
    val batchLoadingHeight = 180.dp
    val batchGridMaxHeight = 300.dp
    val maxContentWidth = 600.dp
    val maxListWidth = 840.dp
}

object Elevation {
    val none = 0.dp
    val level1 = 1.dp
    val level2 = 3.dp
    val level3 = 6.dp
}

object Motion {
    const val Fast = 150
    const val Medium = 250
    const val Slow = 350
    const val FinishPreviewMs = 450L
    const val AutoAdvanceMs = 3000L
    const val FocusRingTimeoutMs = 2000L
    const val DebounceMs = 150L
    const val AutosaveDebounceMs = 700L

    fun <T> spatial() = spring<T>(
        dampingRatio = 0.9f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> effects(durationMillis: Int = Fast) = tween<T>(
        durationMillis = durationMillis,
        easing = FastOutSlowInEasing
    )
}

/**
 * Subtle tactile press compression using spring physics without glow or shimmer.
 */
fun Modifier.pressScale(
    source: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.97f
): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val target = if (enabled && pressed) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = Motion.spatial(),
        label = "pressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
