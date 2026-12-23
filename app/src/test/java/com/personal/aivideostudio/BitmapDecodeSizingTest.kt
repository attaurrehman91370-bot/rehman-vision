package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BitmapDecodeSizingTest {
    @Test
    fun boundsLandscapeImagesByLongestEdge() {
        assertEquals(4, BitmapDecodeSizing.inSampleSize(4000, 3000, 1280))
    }

    @Test
    fun boundsPortraitImagesByLongestEdge() {
        assertEquals(4, BitmapDecodeSizing.inSampleSize(1200, 4000, 1280))
    }

    @Test
    fun keepsSmallImagesAtFullResolution() {
        assertEquals(1, BitmapDecodeSizing.inSampleSize(800, 1200, 1280))
    }

    @Test
    fun rejectsInvalidDimensionsAndLimits() {
        assertThrows(IllegalArgumentException::class.java) {
            BitmapDecodeSizing.inSampleSize(0, 1200, 1280)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BitmapDecodeSizing.inSampleSize(1200, 800, 0)
        }
    }
}
