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
 * matches. Unique images are assigned globally by descending score before any
 * image reuse is considered. Low-confidence matches become explicit missing
 * scenes so a later licensed-image resolver can fill them.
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

        val orderedChunks = chunks.sortedWith(compareBy<NarrationChunk> { it.startMs }.thenBy { it.endMs }.thenBy { it.id })
        if (images.isEmpty()) {
            return orderedChunks.map { missingScene(it) }
        }

        val imageById = images.associateBy { it.id }
        val assignedImageByChunk = mutableMapOf<String, Pair<SceneImageCandidate, Float>>()
        val usedImageIds = mutableSetOf<String>()

        data class Edge(
            val chunk: NarrationChunk,
            val image: SceneImageCandidate,
            val score: Float
        )

        val edges = orderedChunks.flatMap { chunk ->
            images.mapNotNull { image ->
                val raw = chunk.imageSimilarity[image.id] ?: return@mapNotNull null
                if (!raw.isFinite()) return@mapNotNull null
                val score = raw.coerceIn(0f, 1f)
                if (score < minimumSimilarity) return@mapNotNull null
                Edge(chunk, image, score)
            }
        }.sortedWith(
            compareByDescending<Edge> { it.score }
                .thenBy { it.chunk.startMs }
                .thenBy { it.image.originalIndex }
                .thenBy { it.chunk.id }
        )

        // First pass: one distinct source image per narration section where possible.
        for (edge in edges) {
            if (edge.chunk.id in assignedImageByChunk || edge.image.id in usedImageIds) continue
            assignedImageByChunk[edge.chunk.id] = edge.image to edge.score
            usedImageIds.add(edge.image.id)
        }

        // Second pass: reuse only a confident match, and make each reuse visually distinct.
        val useCountByImage = mutableMapOf<String, Int>()
        assignedImageByChunk.values.forEach { (image, _) ->
            useCountByImage[image.id] = (useCountByImage[image.id] ?: 0) + 1
        }

        return orderedChunks.map { chunk ->
            val assigned = assignedImageByChunk[chunk.id]
            if (assigned == null) {
                val reusable = images.mapNotNull { image ->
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
            } else {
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
            }
        }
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
