package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AiOutpaintComposerTest {

    @Test
    fun preservesEveryPixelOutsideFillMaskExactly() {
        val original = intArrayOf(0x11223344, 0x55667788.toInt(), 0x10203040)
        val mask = booleanArrayOf(false, true, false)
        val candidate = intArrayOf(0xffabcdef.toInt(), 0xff010203.toInt(), 0xff998877.toInt())

        val output = AiOutpaintComposer.blend(
            original,
            mask,
            listOf(AiOutpaintComposer.Candidate(candidate)),
        )

        assertEquals(original[0], output[0])
        assertEquals(candidate[1], output[1])
        assertEquals(original[2], output[2])
    }

    @Test
    fun blendsCandidatesUsingRelativeWeightsOnlyInsideMask() {
        val original = intArrayOf(0xff123456.toInt())
        val output = AiOutpaintComposer.blend(
            original,
            booleanArrayOf(true),
            listOf(
                AiOutpaintComposer.Candidate(intArrayOf(0xffff0000.toInt()), weight = 1f),
                AiOutpaintComposer.Candidate(intArrayOf(0xff0000ff.toInt()), weight = 3f),
            ),
        )

        assertEquals(0xff3f00bf.toInt(), output[0])
    }

    @Test
    fun perPixelConfidenceCanExcludeAWeakCandidate() {
        val output = AiOutpaintComposer.blend(
            intArrayOf(0xff000000.toInt()),
            booleanArrayOf(true),
            listOf(
                AiOutpaintComposer.Candidate(
                    intArrayOf(0xffff0000.toInt()),
                    confidence = floatArrayOf(0f),
                ),
                AiOutpaintComposer.Candidate(
                    intArrayOf(0xff00ff00.toInt()),
                    confidence = floatArrayOf(1f),
                ),
            ),
        )

        assertEquals(0xff00ff00.toInt(), output[0])
    }

    @Test
    fun rejectsMismatchedCandidateDimensions() {
        assertThrows(IllegalArgumentException::class.java) {
            AiOutpaintComposer.blend(
                intArrayOf(0xff000000.toInt()),
                booleanArrayOf(true),
                listOf(AiOutpaintComposer.Candidate(intArrayOf())),
            )
        }
    }

    @Test
    fun rejectsMaskedPixelsWithoutAnyPositiveConfidence() {
        assertThrows(IllegalArgumentException::class.java) {
            AiOutpaintComposer.blend(
                intArrayOf(0xff000000.toInt()),
                booleanArrayOf(true),
                listOf(
                    AiOutpaintComposer.Candidate(
                        intArrayOf(0xffffffff.toInt()),
                        confidence = floatArrayOf(0f),
                    ),
                ),
            )
        }
    }
}
