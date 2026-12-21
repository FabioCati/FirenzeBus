package com.fabiocati.firenzebus.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Applies Android Material 3 Expressive + CupertinoMaterials (Haze) matte frosted translucency
 * across the 4 exact specification tiers (Ultra Thin, Thin, Regular, Thick) + Inverse toast tier.
 * Intentionally omits iOS specular lens rim highlights to keep the two native visual languages distinct.
 */
@Composable
fun Modifier.hazeFrosted(
    hazeState: HazeState?,
    tier: HazeTier,
    shape: Shape,
    containerTintOverride: Color? = null,
    borderColorOverride: Color? = null,
    borderWidth: Dp = 1.dp,
): Modifier {
    val colors = LocalFirenzeColors.current
    val tintColor = containerTintOverride ?: when (tier) {
        HazeTier.ULTRA_THIN -> colors.hazeUltraThin
        HazeTier.THIN -> colors.hazeThin
        HazeTier.REGULAR -> colors.hazeRegular
        HazeTier.THICK -> colors.hazeThick
        HazeTier.INVERSE -> colors.hazeInverse
    }
    val borderColor = borderColorOverride ?: when (tier) {
        HazeTier.ULTRA_THIN, HazeTier.THICK -> colors.hazeEdge
        HazeTier.THIN, HazeTier.REGULAR -> colors.hazeEdgeSoft
        HazeTier.INVERSE -> Color.White.copy(alpha = 0.10f)
    }
    val fallbackBg = tintColor.copy(alpha = (tintColor.alpha + 0.12f).coerceAtMost(0.96f))
    val opaqueBackdrop = tintColor.copy(alpha = 1f)

    val base = this.clip(shape)
    val hasActiveHazeSource = hazeState != null && hazeState.areas.isNotEmpty()
    val frosted = if (hasActiveHazeSource) {
        val style = HazeStyle(
            backgroundColor = opaqueBackdrop,
            tint = HazeTint(tintColor),
            blurRadius = tier.blurRadius,
            noiseFactor = 0.03f,
            fallbackTint = HazeTint(fallbackBg),
        )
        base.hazeEffect(state = hazeState, style = style)
    } else {
        base.background(fallbackBg, shape)
    }

    return if (borderWidth > 0.dp && borderColor.alpha > 0f) {
        frosted.border(width = borderWidth, color = borderColor, shape = shape)
    } else {
        frosted
    }
}
