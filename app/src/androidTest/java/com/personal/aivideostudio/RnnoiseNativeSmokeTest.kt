package com.personal.aivideostudio

import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.enaium.rnnoise.createRnnoise
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class RnnoiseNativeSmokeTest {
    @Test
    fun nativeDenoiserLoadsAndProcessesOneTenMillisecondFrame() {
        val denoiser = createRnnoise()
        try {
            val input = FloatArray(480) { index ->
                (sin(2.0 * Math.PI * 440.0 * index / 48_000.0) * 0.18).toFloat()
            }
            val output = FloatArray(480)
            val speechProbability = denoiser.processFrame(input, output)
            assertTrue(speechProbability in 0f..1f)
            assertTrue(output.all { it.isFinite() })
        } finally {
            denoiser.close()
        }
    }
}
