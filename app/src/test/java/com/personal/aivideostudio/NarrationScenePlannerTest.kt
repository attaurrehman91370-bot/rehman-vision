package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrationScenePlannerTest {
    @Test
    fun assignsImagesByGlobalSemanticScoreRatherThanUploadOrder() {
        val chunks = listOf(
            NarrationChunk("first", 0L, 4_000L, "mountains", mapOf("image-a" to 0.30f, "image-b" to 0.91f)),
            NarrationChunk("second", 4_000L, 8_000L, "ocean", mapOf("image-a" to 0.96f, "image-b" to 0.20f))
        )
        val images = listOf(SceneImageCandidate("image-a", 0), SceneImageCandidate("image-b", 1))

        val result = NarrationScenePlanner.plan(chunks, images)

        assertEquals(listOf("image-b", "image-a"), result.map { it.imageId })
        assertEquals(listOf(0L, 4_000L), result.map { it.startMs })
        assertTrue(result.all { !it.reused })
    }

    @Test
    fun preservesNarrationTimingExactly() {
        val chunk = NarrationChunk("section", 1_250L, 6_875L, "spoken section", mapOf("photo" to 0.8f))

        val result = NarrationScenePlanner.plan(listOf(chunk), listOf(SceneImageCandidate("photo", 0)))

        assertEquals(1_250L, result.single().startMs)
        assertEquals(6_875L, result.single().endMs)
        assertEquals(5_625L, result.single().endMs - result.single().startMs)
    }

    @Test
    fun marksLowConfidenceMatchAsMissingInsteadOfChoosingIrrelevantImage() {
        val chunk = NarrationChunk("section", 0L, 3_000L, "desert", mapOf("city-photo" to 0.08f))

        val result = NarrationScenePlanner.plan(listOf(chunk), listOf(SceneImageCandidate("city-photo", 0)))

        assertNull(result.single().imageId)
        assertEquals(SceneImageVariation.MISSING, result.single().variation)
    }

    @Test
    fun reusesOnlyWhenUniqueImagesAreExhaustedAndAddsVariation() {
        val chunks = listOf(
            NarrationChunk("one", 0L, 3_000L, "one", mapOf("photo" to 0.9f)),
            NarrationChunk("two", 3_000L, 6_000L, "two", mapOf("photo" to 0.85f))
        )

        val result = NarrationScenePlanner.plan(chunks, listOf(SceneImageCandidate("photo", 0)))

        assertEquals(listOf("photo", "photo"), result.map { it.imageId })
        assertFalse(result[0].reused)
        assertTrue(result[1].reused)
        assertEquals(SceneImageVariation.ORIGINAL, result[0].variation)
        assertEquals(SceneImageVariation.MIRROR, result[1].variation)
    }

    @Test
    fun choosesBestOverallUniqueAssignmentInsteadOfGreedyLocalMaximum() {
        val chunks = listOf(
            NarrationChunk(
                "first", 0L, 3_000L, "first",
                mapOf("image-a" to 0.99f, "image-b" to 0.97f)
            ),
            NarrationChunk(
                "second", 3_000L, 6_000L, "second",
                mapOf("image-a" to 0.98f, "image-b" to 0.23f)
            )
        )
        val images = listOf(
            SceneImageCandidate("image-a", 0),
            SceneImageCandidate("image-b", 1)
        )

        val result = NarrationScenePlanner.plan(chunks, images)

        assertEquals(listOf("image-b", "image-a"), result.map { it.imageId })
        assertTrue(result.all { !it.reused })
        assertEquals(1.95f, result.sumOf { it.similarity.toDouble() }.toFloat(), 0.0001f)
    }

    @Test
    fun leavesUnmatchedSectionsExplicitWhenNoImagesExist() {
        val chunks = listOf(NarrationChunk("one", 0L, 2_000L, "text", emptyMap()))

        val result = NarrationScenePlanner.plan(chunks, emptyList())

        assertEquals(1, result.size)
        assertEquals(SceneImageVariation.MISSING, result.single().variation)
        assertNull(result.single().imageId)
    }

    @Test
    fun sortsOutputByNarrationTimestamp() {
        val chunks = listOf(
            NarrationChunk("later", 5_000L, 8_000L, "later", mapOf("b" to 0.8f)),
            NarrationChunk("earlier", 0L, 3_000L, "earlier", mapOf("a" to 0.8f))
        )
        val images = listOf(SceneImageCandidate("a", 0), SceneImageCandidate("b", 1))

        val result = NarrationScenePlanner.plan(chunks, images)

        assertEquals(listOf("earlier", "later"), result.map { it.narrationChunkId })
    }
}
