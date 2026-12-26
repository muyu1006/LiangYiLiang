package com.example.liangyiliang.ui.env

import com.example.liangyiliang.R

enum class EnvironmentGrade(val label: Int, val color: Int) {
    EXCELLENT(R.string.env_grade_excellent, R.color.success),
    GOOD(R.string.env_grade_good, R.color.accent),
    FAIR(R.string.env_grade_fair, R.color.amber),
    POOR(R.string.env_grade_poor, R.color.danger);

    companion object {
        fun forScore(score: Int) = when {
            score >= 85 -> EXCELLENT
            score >= 70 -> GOOD
            score >= 55 -> FAIR
            else -> POOR
        }
    }
}
