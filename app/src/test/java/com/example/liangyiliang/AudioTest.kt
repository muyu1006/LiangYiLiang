package com.example.liangyiliang

import com.example.liangyiliang.audio.AudioEngine
import com.example.liangyiliang.audio.Fft
import com.example.liangyiliang.domain.DecibelStats
import com.example.liangyiliang.domain.SoundLevel
import com.example.liangyiliang.domain.SpectrumAnalyzer
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioTest {
    @Test fun rmsUsesOnlyReadSamples() {
        assertEquals(100f, AudioEngine.rmsOf(shortArrayOf(-100, 100, 30000), 2), 0f)
        assertEquals(0f, AudioEngine.rmsOf(shortArrayOf(100), 0), 0f)
    }

    @Test fun rmsUsesPowerAndAvoidsOverflow() {
        assertEquals(23170.475f, AudioEngine.rmsOf(shortArrayOf(0, Short.MIN_VALUE), 2), 0.01f)
    }

    @Test fun halfScaleIsSixDbBelowFullScale() {
        assertEquals(0f, AudioEngine.dbfsOf(32768f), 0f)
        assertEquals(-6.0206f, AudioEngine.dbfsOf(16384f), 0.001f)
    }

    @Test fun silenceHasFiniteFloor() {
        val floor = AudioEngine.dbfsOf(0f)
        assertTrue(floor.isFinite() && floor < -100f)
        assertEquals(0f, SoundLevel.normalize(floor), 0f)
    }

    @Test fun calibrationPrecedesDisplayClipping() {
        assertEquals(115f, SoundLevel.relativeDb(0f, 115), 0f)
        assertEquals(1f, SoundLevel.normalize(115f), 0f)
        assertEquals(0.5f, SoundLevel.normalize(65f), 0f)
        assertEquals(SoundLevel.Grade.LOUD, SoundLevel.grade(65f))
    }

    @Test fun invalidFramesLeaveStatisticsEmpty() {
        val stats = DecibelStats()
        assertFalse(stats.add(Float.NaN, 1))
        assertFalse(stats.add(Float.POSITIVE_INFINITY, 2))
        assertFalse(stats.hasSample)
        assertNull(stats.average)
    }

    @Test fun extremesStartAtFirstReadingEvenOutsideGauge() {
        val stats = DecibelStats()
        stats.add(-10f, 0)
        assertEquals(-10f, stats.max, 0f)
        assertEquals(-10f, stats.min, 0f)
        stats.add(114f, 40)
        assertEquals(114f, stats.max, 0f)
        assertEquals(-10f, stats.min, 0f)
        assertEquals(52f, stats.average!!, 0f)
    }

    @Test fun peakHoldsThenDecaysIndependentlyOfMax() {
        val stats = DecibelStats()
        stats.add(85f, 0)
        stats.add(50f, 3000)
        assertEquals(85f, stats.peak, 0f)
        stats.add(50f, 3033)
        assertEquals(83.9f, stats.peak, 0.001f)
        assertEquals(85f, stats.max, 0f)
    }

    @Test fun impulseHasFlatTransform() {
        val re = floatArrayOf(1f, 0f, 0f, 0f)
        val im = FloatArray(4)
        Fft.transform(re, im)
        assertArrayEquals(FloatArray(4) { 1f }, re, 0.0001f)
        assertArrayEquals(FloatArray(4), im, 0.0001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPowerOfTwo() = Fft.transform(FloatArray(6), FloatArray(6))

    @Test fun detectsKnownToneAcrossRingWrapAndBothScales() {
        val analyzer = SpectrumAnalyzer()
        val hz = 1000.0
        val pcm = ShortArray(1470) { (16000 * sin(2 * PI * hz * it / 44100)).toInt().toShort() }
        analyzer.push(pcm, pcm.size)
        for (log in listOf(true, false)) {
            val frame = analyzer.analyze(log)
            assertEquals(hz.toFloat(), frame.dominantHz, analyzer.resolutionHz / 2)
            assertEquals(frame.dominantHz, frame.peaks.first(), 0f)
            assertTrue(frame.bands.all { it in 0f..1f })
        }
        analyzer.reset()
        assertTrue(analyzer.analyze(false).peaks.isEmpty())
    }
}
