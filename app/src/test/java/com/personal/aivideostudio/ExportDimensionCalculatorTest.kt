package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportDimensionCalculatorTest {
    @Test
    fun portrait916UsesEvenDimensions() {
        val size = ExportDimensionCalculator.forAspectRatio(1080, 9f / 16f)
        assertEquals(1080, size.width)
        assertEquals(1920, size.height)
    }

    @Test
    fun landscape169UsesEvenDimensions() {
        val size = ExportDimensionCalculator.forAspectRatio(1080, 16f / 9f)
        assertEquals(1920, size.width)
        assertEquals(1080, size.height)
    }

    @Test
    fun square11UsesEvenDimensions() {
        val size = ExportDimensionCalculator.forAspectRatio(1080, 1f)
        assertEquals(1080, size.width)
        assertEquals(1080, size.height)
    }

    @Test
    fun dimensionsAreNeverZeroOrOdd() {
        val size = ExportDimensionCalculator.forAspectRatio(1, Float.NaN)
        assertTrue(size.width >= 2 && size.width % 2 == 0)
        assertTrue(size.height >= 2 && size.height % 2 == 0)
    }
}
