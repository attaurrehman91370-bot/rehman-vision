package com.personal.aivideostudio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RnnoiseFrameChunkerTest {
    private val identity: (Int, FloatArray, FloatArray) -> Unit = { _, input, output ->
        input.copyInto(output)
    }

    private fun pcm(samples: ShortArray): ByteBuffer =
        ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder()).also { buffer ->
            samples.forEach { buffer.putShort(it) }
            buffer.flip()
        }

    private fun run(channels: Int, totalFrames: Int, chunkSamples: Int): ShortArray {
        val chunker = RnnoiseFrameChunker(channels, identity)
        val source = ShortArray(totalFrames * channels) { ((it % 2000) - 1000).toShort() }
        val result = ArrayList<Short>()
        var offset = 0
        while (offset < source.size) {
            val end = minOf(source.size, offset + chunkSamples)
            val input = pcm(source.copyOfRange(offset, end))
            val output = ByteBuffer.allocate(chunker.maxOutputBytes(input.remaining())).order(ByteOrder.nativeOrder())
            chunker.queue(input, output)
            output.flip()
            while (output.remaining() >= 2) result.add(output.short)
            offset = end
        }
        val tail = ByteBuffer.allocate(chunker.flushOutputBytes()).order(ByteOrder.nativeOrder())
        chunker.flush(tail)
        tail.flip()
        while (tail.remaining() >= 2) result.add(tail.short)
        return result.toShortArray()
    }

    @Test
    fun monoOutputKeepsEverySampleIncludingPartialTail() {
        val total = 480 * 3 + 123
        val out = run(1, total, 1000)
        assertEquals(total, out.size)
    }

    @Test
    fun stereoOutputKeepsEverySampleIncludingPartialTail() {
        val total = 480 * 2 + 77
        val out = run(2, total, 900)
        assertEquals(total * 2, out.size)
    }

    @Test
    fun streamShorterThanOneBlockIsNotDropped() {
        assertEquals(10, run(1, 10, 4).size)
        assertEquals(2, run(2, 1, 1).size)
    }

    @Test
    fun exactMultipleOfBlockProducesNoExtraTail() {
        assertEquals(480 * 4, run(1, 480 * 4, 480).size)
    }

    @Test
    fun identityProcessingPreservesSampleValuesWithinOneStep() {
        val total = 480 + 50
        val out = run(1, total, 333)
        for (i in out.indices) {
            val expected = ((i % 2000) - 1000)
            assertTrue("sample $i", kotlin.math.abs(out[i] - expected) <= 1)
        }
    }

    @Test
    fun flushWithoutPendingInputWritesNothing() {
        val chunker = RnnoiseFrameChunker(2, identity)
        assertEquals(0, chunker.flushOutputBytes())
        chunker.flush(ByteBuffer.allocate(0))
    }

    @Test
    fun oddSampleSplitAcrossBuffersKeepsChannelAlignment() {
        val chunker = RnnoiseFrameChunker(2, identity)
        val first = pcm(shortArrayOf(100, 200, 300))
        val second = pcm(shortArrayOf(400))
        val out = ByteBuffer.allocate(64).order(ByteOrder.nativeOrder())
        chunker.queue(first, out)
        chunker.queue(second, out)
        assertEquals(0, out.position())
        assertEquals(4 * 2, chunker.flushOutputBytes())
        chunker.flush(out)
        out.flip()
        assertEquals(4, out.remaining() / 2)
        assertTrue(kotlin.math.abs(out.short - 100) <= 1)
        assertTrue(kotlin.math.abs(out.short - 200) <= 1)
    }

    @Test
    fun resetDropsBufferedAudio() {
        val chunker = RnnoiseFrameChunker(1, identity)
        chunker.queue(pcm(ShortArray(20) { 5 }), ByteBuffer.allocate(0))
        chunker.reset()
        assertEquals(0, chunker.flushOutputBytes())
    }
}
