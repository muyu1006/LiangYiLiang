package com.example.liangyiliang

import com.example.liangyiliang.data.RecordEntity
import com.example.liangyiliang.data.RecordType
import com.example.liangyiliang.domain.Attitude
import com.example.liangyiliang.domain.EnvironmentScore
import com.example.liangyiliang.ui.torch.BlinkPattern
import com.example.liangyiliang.util.CsvExporter
import org.junit.Assert.*
import org.junit.Test

class MeasurementTest {
    private val up = floatArrayOf(0f, 0f, 9.81f)

    @Test fun tiltAxesAndSign() {
        assertArrayEquals(floatArrayOf(0f, 0f), Attitude.tiltDegrees(up), 0.001f)
        assertArrayEquals(floatArrayOf(-45f, 0f), Attitude.tiltDegrees(floatArrayOf(-1f, 0f, 1f)), 0.001f)
    }

    @Test fun headingUsesMagneticNorthAndRejectsCollinearVectors() {
        assertEquals(0f, Attitude.headingDegrees(up, floatArrayOf(0f, 1f, 0f)), 0.001f)
        assertEquals(90f, Attitude.headingDegrees(up, floatArrayOf(-1f, 0f, 0f)), 0.001f)
        assertTrue(Attitude.headingDegrees(up, up).isNaN())
    }

    @Test fun smoothingCrossesNorthByShortArc() {
        val heading = Attitude.smoothHeading(359f, 1f, 0.5f)
        assertEquals(0f, heading % 360f, 0.001f)
    }

    @Test fun idealStudyConditionsScoreFullMarks() {
        assertEquals(100, EnvironmentScore.compute(35.0, 4.0, 500.0, 40.0))
        assertEquals(0, EnvironmentScore.compute(null, null, null, null))
    }

    @Test fun singleSourceUsesItsOwnWeights() {
        assertEquals(65, EnvironmentScore.compute(null, null, 150.0, null))
        assertEquals(58, EnvironmentScore.compute(60.0, 0.0, null, null))
    }

    @Test fun noisyUnstableEnvironmentHasLowerScore() {
        assertEquals(38, EnvironmentScore.compute(95.0, 18.0, 400.0, 1000.0))
    }

    @Test fun existingKeysRoundTrip() {
        val keys = listOf("DECIBEL", "TILT", "AZIMUTH", "LUX", "ALTITUDE", "ENV")
        keys.forEach { assertEquals(it, RecordType.of(it).key) }
    }

    @Test fun unknownKeysNeverBecomeDecibels() {
        for (key in listOf(null, "", "OLD", "lux", "UNKNOWN")) {
            assertEquals(RecordType.UNKNOWN, RecordType.of(key))
        }
    }

    @Test fun csvPreservesRawTypeAndEscapesQuotesAndLineBreaks() {
        val row = RecordEntity(7, "OLD,1", 1.25, "u", "bad\"json", "a\rb\nc", 123)
        val csv = CsvExporter.encode(listOf(row))
        assertTrue(csv.substringAfter('\n').startsWith("7,\"OLD,1\",1.25,u,\"bad\"\"json\",\"a\rb\nc\",123,"))
    }

    @Test fun sosHasNinePulsesAndCorrectGaps() {
        val flashes = BlinkPattern.sos
        assertEquals(listOf(1,1,1,3,3,3,1,1,1).map { it * 170L }, flashes.map { it.onMs })
        assertEquals(listOf(1,1,3,1,1,3,1,1,7).map { it * 170L }, flashes.map { it.offMs })
        assertEquals(1000L, BlinkPattern.custom(10).single().let { it.onMs + it.offMs })
    }
}
