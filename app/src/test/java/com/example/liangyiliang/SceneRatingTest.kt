package com.example.liangyiliang

import com.example.liangyiliang.domain.*
import org.junit.Assert.*
import org.junit.Test

class SceneRatingTest {
    private fun samples(vararg data: Double) = Samples().apply { data.forEach(::add) }

    @Test fun rejectsMissingInputsAndInvalidPlans() {
        assertNull(ScenePlan().evaluate(null, Samples()))
        assertThrows(IllegalArgumentException::class.java) { ScenePlan(seconds = 4) }
        assertThrows(IllegalArgumentException::class.java) { ScenePlan(seconds = 3601) }
        assertThrows(IllegalArgumentException::class.java) { ScenePlan(weights = listOf(0, 0, 80)) }
        assertThrows(IllegalArgumentException::class.java) { ScenePlan(weights = listOf(-1, 80, 0)) }
    }

    @Test fun weightsAreRelativeAndOnlyRealDataContributes() {
        val plan = ScenePlan(Scene.CUSTOM, 5, listOf(1, 3, 0))
        val db = samples(35.0)
        val light = samples(150.0)
        assertEquals(63, plan.evaluate(db, light)!!.score)
        assertEquals(50, plan.evaluate(null, light)!!.score)
        assertEquals(listOf(0, 38, 0), ScenePlan().evaluate(null, light)!!.effective)
        val only = ScenePlan(Scene.CUSTOM, 3600, listOf(0, 1, 1))
        assertEquals(50, only.evaluate(db, light)!!.score)
        assertNull(only.evaluate(db, null))
    }

    @Test fun sleepRewardsDarknessAndPenalizesSuddenChanges() {
        val plan = ScenePlan(Scene.SLEEP)
        assertEquals(100, plan.evaluate(samples(30.0, 30.0), samples(1.0, 1.0))!!.score)
        val sudden = samples(20.0, 40.0, 20.0)
        assertEquals(20.0, sudden.jump, 0.01)
        assertEquals(16.0, plan.evaluate(sudden, null)!!.parts[2]!!, 0.001)
        assertTrue(plan.evaluate(null, samples(400.0))!!.score < 10)
        assertEquals(100, ScenePlan().evaluate(null, samples(400.0))!!.score)
    }

    @Test fun officeAndStudyHaveDifferentTargets() {
        val db = samples(45.0, 45.0)
        val lux = samples(700.0, 700.0)
        assertEquals(100, ScenePlan(Scene.OFFICE).evaluate(db, lux)!!.score)
        assertEquals(86, ScenePlan().evaluate(db, lux)!!.score)
    }

    @Test fun decimationDoesNotChangeStatsOrDropEndpoints() {
        val data = Samples()
        for (i in 1..18000) data.add(i.toDouble())
        data.add(Double.NaN)
        assertEquals(9000.5, data.mean, 0.001)
        assertEquals(18000, data.count)
        assertTrue(data.curve().size <= 120)
        assertEquals(1.0, data.curve().first(), 0.0)
        assertEquals(18000.0, data.curve().last(), 0.0)
        assertEquals(2.0, samples(1.0, 5.0).spread, 0.0)
    }
}
