package com.example.liangyiliang.domain

import kotlin.math.max
import kotlin.math.roundToInt

internal object EnvironmentScore {
    private const val IDEAL_DB = 35f
    private const val DB_STABLE_SD = 4f
    private const val LUX_STABLE_SD = 40f
    private const val IDEAL_LUX_MIN = 300f
    private const val IDEAL_LUX_MAX = 500f

    fun compute(
        avgDb: Double?,
        sdDb: Double?,
        avgLux: Double?,
        sdLux: Double?
    ): Int {
        val noiseMean = avgDb?.let { db ->
            (100f - max(0f, db.toFloat() - IDEAL_DB) * 2.4f).coerceIn(0f, 100f)
        }
        val lightMean = avgLux?.let { lux -> lightScore(lux.toFloat()) }
        val noiseStable = sdDb?.let { sd ->
            (100f - max(0f, sd.toFloat() - DB_STABLE_SD) * 12f).coerceIn(0f, 100f)
        }
        val lightStable = sdLux?.let { sd ->
            (100f - max(0f, sd.toFloat() - LUX_STABLE_SD) * 0.12f).coerceIn(0f, 100f)
        }

        val score = when {
            noiseMean != null && lightMean != null -> {
                val stable = 0.5f * (noiseStable ?: 100f) + 0.5f * (lightStable ?: 100f)
                0.42f * noiseMean + 0.38f * lightMean + 0.20f * stable
            }
            noiseMean != null -> 0.7f * noiseMean + 0.3f * (noiseStable ?: 100f)
            lightMean != null -> 0.7f * lightMean + 0.3f * (lightStable ?: 100f)
            else -> 0f
        }
        return score.roundToInt().coerceIn(0, 100)
    }

    private fun lightScore(lux: Float): Float = when {
        lux in IDEAL_LUX_MIN..IDEAL_LUX_MAX -> 100f
        lux < IDEAL_LUX_MIN -> (lux / IDEAL_LUX_MIN * 100f).coerceIn(0f, 100f)
        else -> (100f - (lux - IDEAL_LUX_MAX) / 500f * 25f).coerceIn(45f, 100f)
    }
}
