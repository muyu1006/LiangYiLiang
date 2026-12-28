package com.example.liangyiliang

import com.example.liangyiliang.game.*
import com.example.liangyiliang.ui.lab.*
import org.junit.Assert.*
import org.junit.Test

class LabAndMazeTest {
    @Test fun frequencyNeverIncludesPauseAndVectorsAreCopied() {
        val series = LabSeries(3)
        series.resume()
        val values = floatArrayOf(-2f, 4f, 7f)
        series.accept(10, values)
        values[0] = 9f
        series.accept(20_000_010, values)
        assertEquals(50.0, series.hz!!, 0.001)
        series.pause()
        assertFalse(series.accept(22_000_010, floatArrayOf(-9f, 0f, 0f)))
        assertEquals(-2f, series.samples.first().values[0])
        series.resume()
        series.accept(90_000_000_000, floatArrayOf(0f, -1f, 2f))
        assertNull(series.hz)
        series.accept(90_050_000_000, values)
        assertEquals(20.0, series.hz!!, 0.001)
        assertArrayEquals(floatArrayOf(-2f, -1f, 2f), series.low, 0f)
        assertArrayEquals(floatArrayOf(9f, 4f, 7f), series.high, 0f)
        assertEquals(listOf(1, 1, 2, 2), series.samples.map { it.segment })
    }

    @Test fun invalidAndOutOfOrderSamplesAreIgnoredAndCapacityFreezes() {
        val series = LabSeries(1, 2)
        series.resume()
        assertFalse(series.accept(1, floatArrayOf(Float.NaN)))
        assertFalse(series.accept(2, floatArrayOf()))
        assertTrue(series.accept(3, floatArrayOf(4f)))
        assertFalse(series.accept(2, floatArrayOf(3f)))
        assertTrue(series.accept(4, floatArrayOf(2f)))
        series.resume()
        assertFalse(series.running)
        assertFalse(series.accept(5, floatArrayOf(6f)))
        assertEquals(4f, series.high[0])
    }

    @Test fun exportPreservesRawExtraChannelsAndPrecision() {
        val series = LabSeries(3)
        series.resume()
        series.accept(1234567890123456L, floatArrayOf(1.234567f, -3f, 0f, 0.15f))
        val snapshot = series.samples.toList()
        series.accept(1234567890123457L, floatArrayOf(0f, 0f, 0f))
        val csv = buildString { writeLabCsv(this, "lab,1", 1, "m/s²", 3, snapshot) }
        assertEquals("sensor,type,unit,segment,timestamp_ns,x,y,z,value_3\r\n" +
            "\"lab,1\",1,m/s²,1,1234567890123456,1.234567,-3.0,0.0,0.15\r\n", csv)
    }

    @Test fun allExperimentsMeasureChangesAndRememberPeak() {
        for (experiment in Experiment.entries) {
            val trial = Experiment.Trial(experiment, floatArrayOf(0f, 0f, 0f))
            trial.observe(floatArrayOf(3f, 4f, 12f))
            trial.observe(floatArrayOf(0f, 0f, 0f))
            assertEquals(0.0, trial.delta, 0.0)
            val expected = when (experiment) {
                Experiment.TILT -> 12.0
                Experiment.LIGHT -> 3.0
                else -> 13.0
            }
            assertEquals(expected, trial.peak, 0.001)
        }
    }

    @Test fun calibrationRequiresFreshStableSamples() {
        val c = TiltControl()
        repeat(20) { c.sample(8f, 20f, it * 20_000_000L) }
        assertTrue(c.calibrate(400_000_000))
        assertEquals(8f, c.originX)
        assertEquals(20f, c.originY)
        assertFalse(c.calibrate(800_000_000))
        c.sample(28f, 20f, 810_000_000)
        assertFalse(c.calibrate(820_000_000))
        repeat(25) { c.sample(75f, 0f, it * 20_000_000L) }
        assertFalse(c.calibrate(500_000_000))
    }

    @Test fun sensitivityHasDeadZoneSymmetryAndLimit() {
        val c = TiltControl()
        assertEquals(0f, c.response(-1f, 150), 0f)
        assertEquals(42f, c.response(60f, 150))
        assertTrue(c.response(12f, 65) < c.response(12f, 100))
        assertTrue(c.response(12f, 150) > c.response(12f, 100))
        assertEquals(-c.response(12f, 65), c.response(-12f, 65))
    }

    @Test fun levelsPreserveIndicesAndTargets() {
        GameLevels.levels.forEachIndexed { i, l ->
            assertEquals(i, l.index)
            assertEquals(3, GameScoring.starsOf(l, l.parSec * 1000L, l.parCollisions))
            assertEquals(2, GameScoring.starsOf(l, l.parSec * 1000L, l.parCollisions + 1))
            assertTrue(AiDifficulty.entries.map { GameScoring.aiTargetMs(l, it) }.zipWithNext().all { it.first > it.second })
            assertTrue(l.flames.all { it.periodMs - it.onMs >= 1200 })
        }
    }
}
