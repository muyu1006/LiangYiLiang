package com.example.liangyiliang

import com.example.liangyiliang.domain.Bearing
import com.example.liangyiliang.domain.MagneticQuality
import com.example.liangyiliang.domain.MagneticQuality.Issue
import com.example.liangyiliang.domain.SoundSession
import com.example.liangyiliang.ui.torch.BlinkPattern
import com.example.liangyiliang.ui.torch.TorchTimer
import org.junit.Assert.*
import org.junit.Test

class CoreToolsTest {
    @Test fun shortestArcInBothDirections() {
        assertEquals(2f, Bearing.turn(359f, 1f), 0f)
        assertEquals(-2f, Bearing.turn(1f, 359f), 0f)
        assertEquals(-180f, Bearing.turn(0f, 180f), 0f)
        assertEquals(0f, Bearing.turn(360f, 0f), 0f)
    }

    @Test fun filterHandlesNorthOppositeAndLongGaps() {
        val across = Bearing.follow(359f, 1f, 50)
        assertTrue(across in 359f..360f)
        var angle = 0f
        repeat(25) { angle = Bearing.follow(angle, 180f, 50) }
        assertEquals(180f, angle, 0.2f)
        assertEquals(5f, Bearing.follow(180f, 5f, 501), 0f)
        assertEquals(37f, Bearing.follow(Float.NaN, 37f, 1), 0f)
    }

    @Test fun fieldWarningHasHysteresisAndQualityFallback() {
        val q = MagneticQuality()
        assertEquals(Issue.STRONG, q.assess(86f, false, true))
        assertEquals(Issue.STRONG, q.assess(82f, false, true))
        assertNull(q.assess(80f, false, true))
        assertEquals(Issue.WEAK, q.assess(19f, false, true))
        assertEquals(Issue.WEAK, q.assess(21f, false, true))
        assertEquals(Issue.LOW_ACCURACY, q.assess(23f, true, true))
        assertEquals(Issue.UNSTABLE, q.assess(48f, false, false))
    }

    @Test fun modeChangeKeepsDeadlineAndOffCancelsIt() {
        val timer = TorchTimer()
        timer.configure(10, 1000, false)
        assertNull(timer.remainingMs(2000))
        timer.start(2000)
        timer.start(3000)
        assertEquals(1L, timer.remainingMs(11999))
        assertEquals(0L, timer.remainingMs(12000))
        assertEquals(0L, timer.remainingMs(12001))
        timer.clear()
        assertNull(timer.remainingMs(12500))
        timer.start(13000)
        assertEquals(10000L, timer.remainingMs(13000))
        timer.configure(1, 14000, true)
        assertEquals(500L, timer.remainingMs(14500))
        timer.configure(0, 14500, true)
        assertNull(timer.remainingMs(14501))
    }

    @Test fun adjustableBlinkDoesNotAffectSos() {
        for (frequency in 5..20) {
            val pulse = BlinkPattern.custom(frequency).single()
            assertEquals(frequency / 10.0, 1000.0 / (pulse.onMs + pulse.offMs), 0.003)
            assertTrue(pulse.onMs >= 250 && pulse.offMs >= 250)
        }
        assertEquals(9, BlinkPattern.sos.size)
        assertTrue(runCatching { BlinkPattern.custom(0) }.isFailure)
    }

    @Test fun rejectsInvalidAndKeepsEmptyReport() {
        val session = SoundSession()
        assertFalse(session.add(Float.NaN, 100, 0))
        assertFalse(session.add(90f, 0, 0))
        assertNull(session.leq)
        assertEquals(0.0, session.elapsed, 0.0)
        assertTrue(session.finalCurve().isEmpty())
    }

    @Test fun equalDurationSignalsAverageEnergyInsteadOfDb() {
        val session = SoundSession(durationSec = 2, threshold = 60)
        session.add(60f, 44100, 1000)
        session.add(80f, 44100, 2000)
        assertEquals(77.03291378, session.leq!!, 1e-6)
        assertEquals(70f, session.stats.average!!, 0f)
        assertEquals(1.0, session.overSec, 0.0)
        assertEquals(listOf(60.0, 80.0), session.finalCurve())
        assertTrue(session.complete)
    }

    @Test fun partialBlockClampsToDeadlineAndExcludesPausedTime() {
        val session = SoundSession(durationSec = 1, threshold = 70, rate = 100)
        session.add(70f, 75, 0)
        assertFalse(session.complete)
        session.add(80f, 45, 50000)
        assertEquals(1.0, session.elapsed, 0.0)
        assertEquals(0.25, session.overSec, 0.0)
        assertEquals(75.1188336, session.leq!!, 1e-6)
        assertFalse(session.add(110f, 20, 60000))
        assertEquals(80f, session.stats.max, 0f)
    }

    @Test fun longCurveStaysBoundedAndPreservesBothEnds() {
        val session = SoundSession(rate = 2)
        repeat(1800) { session.add(40f, 2, it.toLong()) }
        repeat(1800) { session.add(80f, 2, it.toLong()) }
        assertTrue(session.finalCurve().size in 60..120)
        assertEquals(40.0, session.finalCurve().first(), 0.0001)
        assertEquals(80.0, session.finalCurve().last(), 0.0001)
        assertEquals(3600.0, session.elapsed, 0.0)
        assertFalse(session.complete)
    }
}
