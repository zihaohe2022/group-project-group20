package com.fitfuel.app.model

import java.time.LocalDate

// Hardware integration: one WHOOP day as returned by the FitFuel backend.
// totalCalories is WHOOP's energy expenditure for the cycle, which includes resting calories.
data class WhoopDailySummary(
    val date: LocalDate,
    val cycleInProgress: Boolean = false,
    val cycleHours: Double? = null,
    val totalCalories: Int? = null,
    val strain: Double? = null,
    val recoveryScore: Int? = null,
    val restingHeartRate: Int? = null,
    val weightKg: Double? = null,
    val heightCm: Int? = null,
    val message: String? = null
)
