package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionExportResolutionPolicyTest {
    @Test fun preservesPortraitDimensionsAndBitrateForEveryResolution() {
        val expected = listOf(
            Triple("480p", 480, 852),
            Triple("720p", 720, 1_280),
            Triple("1080p", 1_080, 1_920),
            Triple("4K", 2_160, 3_840)
        )
        val bitrates = listOf(1_500_000, 4_000_000, 8_000_000, 35_000_000)

        expected.forEachIndexed { index, item ->
            val size = TransitionExportResolutionPolicy.resolve(item.first, 9f / 16f)
            assertEquals(item.second, size.width)
            assertEquals(item.third, size.height)
            assertEquals(bitrates[index], size.targetBitrate)
            assertEquals(0, size.width % 2)
            assertEquals(0, size.height % 2)
        }
    }

    @Test fun preservesLandscapeDimensionsForEveryResolution() {
        val expected = listOf(
            Triple("480p", 852, 480),
            Triple("720p", 1_280, 720),
            Triple("1080p", 1_920, 1_080),
            Triple("4K", 3_840, 2_160)
        )

        expected.forEach { item ->
            val size = TransitionExportResolutionPolicy.resolve(item.first, 16f / 9f)
            assertEquals(item.second, size.width)
            assertEquals(item.third, size.height)
        }
    }

    @Test fun squareAndUnknownResolutionUseSafeEvenDimensionsAndDefaultProfile() {
        val size = TransitionExportResolutionPolicy.resolve("unknown", 1f)
        assertEquals(1_080, size.width)
        assertEquals(1_080, size.height)
        assertEquals(8_000_000, size.targetBitrate)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroAspectRatio() {
        TransitionExportResolutionPolicy.resolve("1080p", 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonFiniteAspectRatio() {
        TransitionExportResolutionPolicy.resolve("1080p", Float.POSITIVE_INFINITY)
    }
    @Test fun preservesFourByThreeOutputDimensions() {
        val size = TransitionExportResolutionPolicy.resolve("1080p", 4f / 3f)
        assertEquals(1_440, size.width)
        assertEquals(1_080, size.height)
        assertEquals(0, size.width % 2)
        assertEquals(0, size.height % 2)
    }

}
