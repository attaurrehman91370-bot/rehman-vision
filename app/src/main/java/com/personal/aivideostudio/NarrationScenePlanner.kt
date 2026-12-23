package com.personal.aivideostudio

/**
 * A narration section whose timestamps come from speech recognition / semantic segmentation.
 * Similarity values are produced by the image-understanding layer, not by this planner.
 */
internal data class NarrationChunk(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val imageSimilarity: Map<String, Float>
)

internal data class SceneImageCandidate(
    val id: String,
    val originalIndex: Int
)

internal enum class SceneImageVariation {
    ORIGINAL,
    MIRROR,
    ZOOM_IN,
    ZOOM_OUT,
    MISSING
}

internal data class PlannedNarrationScene(
    val narrationChunkId: String,
    val imageId: String?,
    val startMs: Long,
    val endMs: Long,
    val similarity: Float,
    val reused: Boolean,
    val variation: SceneImageVariation
)

/**
 * Deterministic assignment layer for narration-synchronised scene planning.
 *
 * The planner consumes timestamped narration chunks and externally-computed
 * text-to-image similarity scores. It never transcribes audio or invents visual
 * matches. A maximum-weight one-to-one assignment is used before reuse is
 * considered, preventing a locally strong match from blocking a better overall
 * arrangement. Low-confidence matches become explicit missing scenes.
 */
internal object NarrationScenePlanner {
    fun plan(
        chunks: List<NarrationChunk>,
        images: List<SceneImageCandidate>,
        minimumSimilarity: Float = 0.22f
    ): List<PlannedNarrationScene> {
        require(minimumSimilarity.isFinite() && minimumSimilarity in 0f..1f) {
            "minimumSimilarity must be between 0 and 1"
        }
        require(chunks.map { it.id }.toSet().size == chunks.size) {
            "Narration chunk IDs must be unique"
        }
        require(images.map { it.id }.toSet().size == images.size) {
            "Image IDs must be unique"
        }
        require(chunks.all { it.id.isNotBlank() && it.startMs >= 0L && it.endMs > it.startMs }) {
            "Narration chunks must have non-empty IDs and valid positive time ranges"
        }
        require(images.all { it.id.isNotBlank() && it.originalIndex >= 0 }) {
            "Image candidates must have non-empty IDs and non-negative source indexes"
        }

        if (chunks.isEmpty()) return emptyList()

        val orderedChunks = chunks.sortedWith(
            compareBy<NarrationChunk> { it.startMs }.thenBy { it.endMs }.thenBy { it.id }
        )
        if (images.isEmpty()) return orderedChunks.map(::missingScene)

        val orderedImages = images.sortedWith(
            compareBy<SceneImageCandidate> { it.originalIndex }.thenBy { it.id }
        )
        val assignedImageByChunk = assignUniqueImages(
            orderedChunks,
            orderedImages,
            minimumSimilarity
        )

        val useCountByImage = mutableMapOf<String, Int>()
        assignedImageByChunk.values.forEach { (image, _) ->
            useCountByImage[image.id] = (useCountByImage[image.id] ?: 0) + 1
        }

        return orderedChunks.map { chunk ->
            val assigned = assignedImageByChunk[chunk.id]
            if (assigned != null) {
                val (image, score) = assigned
                PlannedNarrationScene(
                    narrationChunkId = chunk.id,
                    imageId = image.id,
                    startMs = chunk.startMs,
                    endMs = chunk.endMs,
                    similarity = score,
                    reused = false,
                    variation = SceneImageVariation.ORIGINAL
                )
            } else {
                val reusable = orderedImages.mapNotNull { image ->
                    val raw = chunk.imageSimilarity[image.id] ?: return@mapNotNull null
                    if (!raw.isFinite()) return@mapNotNull null
                    val score = raw.coerceIn(0f, 1f)
                    if (score < minimumSimilarity) null else image to score
                }.sortedWith(
                    compareByDescending<Pair<SceneImageCandidate, Float>> { it.second }
                        .thenBy { it.first.originalIndex }
                        .thenBy { it.first.id }
                ).firstOrNull()

                if (reusable == null) {
                    missingScene(chunk)
                } else {
                    val (image, score) = reusable
                    val useIndex = useCountByImage[image.id] ?: 1
                    useCountByImage[image.id] = useIndex + 1
                    PlannedNarrationScene(
                        narrationChunkId = chunk.id,
                        imageId = image.id,
                        startMs = chunk.startMs,
                        endMs = chunk.endMs,
                        similarity = score,
                        reused = true,
                        variation = variationFor(useIndex)
                    )
                }
            }
        }
    }

    /**
     * Hungarian assignment in O(rows^2 * columns). Dummy columns allow a chunk
     * to remain unmatched rather than taking an image below the confidence floor.
     */
    private fun assignUniqueImages(
        chunks: List<NarrationChunk>,
        images: List<SceneImageCandidate>,
        minimumSimilarity: Float
    ): Map<String, Pair<SceneImageCandidate, Float>> {
        val rowCount = chunks.size
        val imageCount = images.size
        val columnCount = imageCount + rowCount
        val invalidCost = 1_000_000.0

        val costs = Array(rowCount) { row ->
            DoubleArray(columnCount) { column ->
                if (column >= imageCount) {
                    0.0
                } else {
                    val raw = chunks[row].imageSimilarity[images[column].id]
                    if (raw == null || !raw.isFinite()) {
                        invalidCost
                    } else {
                        val score = raw.coerceIn(0f, 1f)
                        if (score < minimumSimilarity) invalidCost else -score.toDouble()
                    }
                }
            }
        }

        // 1-indexed Hungarian potentials and matching arrays. rows <= columns.
        val u = DoubleArray(rowCount + 1)
        val v = DoubleArray(columnCount + 1)
        val p = IntArray(columnCount + 1)
        val way = IntArray(columnCount + 1)

        for (row in 1..rowCount) {
            p[0] = row
            var column0 = 0
            val minValue = DoubleArray(columnCount + 1) { Double.POSITIVE_INFINITY }
            val used = BooleanArray(columnCount + 1)

            do {
                used[column0] = true
                val row0 = p[column0]
                var delta = Double.POSITIVE_INFINITY
                var column1 = 0

                for (column in 1..columnCount) {
                    if (used[column]) continue
                    val reducedCost = costs[row0 - 1][column - 1] - u[row0] - v[column]
                    if (reducedCost < minValue[column]) {
                        minValue[column] = reducedCost
                        way[column] = column0
                    }
                    if (minValue[column] < delta) {
                        delta = minValue[column]
                        column1 = column
                    }
                }

                for (column in 0..columnCount) {
                    if (used[column]) {
                        u[p[column]] += delta
                        v[column] -= delta
                    } else {
                        minValue[column] -= delta
                    }
                }
                column0 = column1
            } while (p[column0] != 0)

            do {
                val previousColumn = way[column0]
                p[column0] = p[previousColumn]
                column0 = previousColumn
            } while (column0 != 0)
        }

        val assigned = mutableMapOf<String, Pair<SceneImageCandidate, Float>>()
        for (column in 1..imageCount) {
            val row = p[column]
            if (row == 0) continue
            val chunk = chunks[row - 1]
            val image = images[column - 1]
            val raw = chunk.imageSimilarity[image.id] ?: continue
            if (!raw.isFinite()) continue
            val score = raw.coerceIn(0f, 1f)
            if (score >= minimumSimilarity) assigned[chunk.id] = image to score
        }
        return assigned
    }

    private fun variationFor(useIndex: Int): SceneImageVariation = when (useIndex % 4) {
        1 -> SceneImageVariation.MIRROR
        2 -> SceneImageVariation.ZOOM_IN
        3 -> SceneImageVariation.ZOOM_OUT
        else -> SceneImageVariation.MIRROR
    }

    private fun missingScene(chunk: NarrationChunk) = PlannedNarrationScene(
        narrationChunkId = chunk.id,
        imageId = null,
        startMs = chunk.startMs,
        endMs = chunk.endMs,
        similarity = 0f,
        reused = false,
        variation = SceneImageVariation.MISSING
    )
}
