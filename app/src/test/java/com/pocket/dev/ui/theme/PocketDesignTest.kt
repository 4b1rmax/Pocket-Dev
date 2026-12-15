package com.pocket.dev.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PocketDesignTest {
    @Test
    fun shapes_areSoftAndLayered() {
        assertEquals(RoundedCornerShape(12.dp), PocketShapes.small)
        assertEquals(RoundedCornerShape(20.dp), PocketShapes.medium)
        assertEquals(RoundedCornerShape(28.dp), PocketShapes.large)
        assertEquals(RoundedCornerShape(36.dp), PocketShapes.extraLarge)
    }

    @Test
    fun spacing_isMonotonicFourDpGrid() {
        assertTrue(PocketSpacing.xs < PocketSpacing.sm)
        assertTrue(PocketSpacing.sm < PocketSpacing.md)
        assertTrue(PocketSpacing.md < PocketSpacing.lg)
        assertTrue(PocketSpacing.lg < PocketSpacing.xl)
        assertTrue(PocketSpacing.xl < PocketSpacing.xxl)
        assertEquals(4.dp, PocketSpacing.xs)
        assertEquals(20.dp, PocketSpacing.screen)
    }

    @Test
    fun radii_matchShapeScale() {
        assertEquals(12.dp, PocketRadii.chip)
        assertEquals(20.dp, PocketRadii.card)
        assertEquals(28.dp, PocketRadii.sheet)
    }

    @Test
    fun typography_hasCompactLabelTracking() {
        // Uppercase section labels rely on wide tracking (0.9sp) in the label styles.
        assertEquals(0.9f, PocketTypography.labelSmall.letterSpacing.value, 0.001f)
        assertEquals(28f, PocketTypography.headlineMedium.fontSize.value, 0.001f)
    }
}
