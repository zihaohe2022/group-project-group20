package com.fitfuel.app.domain

import com.fitfuel.app.model.WhoopDailySummary
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

// Hardware integration: values to write into the Daily screen after a WHOOP sync.
// A null field means "leave what the user typed".
data class WhoopFieldUpdate(
    val weight: String?,
    val height: String?,
    val caloriesBurned: String?,
    val note: String
)

// Hardware integration: pure mapping from a WHOOP day to FitFuel's Daily inputs (JVM unit-tested).
object WhoopDayMapper {
    // WHOOP's day total includes resting energy, while FitFuel's target already adds BMR on top of
    // "Calories Burned". Only the part above resting energy for the elapsed cycle is activity.
    fun restingCalories(bmr: Int, cycleHours: Double): Int = (bmr * cycleHours / 24.0).roundToInt()

    fun activeCalories(totalCalories: Int, cycleHours: Double, bmr: Int): Int =
        max(0, totalCalories - restingCalories(bmr, cycleHours))

    fun toFieldUpdate(
        summary: WhoopDailySummary,
        currentWeight: String,
        currentHeight: String,
        age: String,
        sex: String
    ): WhoopFieldUpdate {
        val weight = summary.weightKg?.roundToInt()?.takeIf { it > 0 }?.toString()
        val height = summary.heightCm?.takeIf { it > 0 }?.toString()
        val bmr = NutritionCalculator.calculateBmr(
            weight = (weight ?: currentWeight).toIntOrNull(),
            height = (height ?: currentHeight).toIntOrNull(),
            age = age.toIntOrNull(),
            sex = sex
        )

        val notes = mutableListOf<String>()
        if (weight != null || height != null) notes += "Weight and height updated from WHOOP."

        val total = summary.totalCalories
        val hours = summary.cycleHours
        val caloriesBurned = when {
            total == null || hours == null -> {
                notes += summary.message ?: "WHOOP has no calories for this day yet."
                null
            }
            bmr == null -> {
                notes += "Enter your age (plus weight and height if WHOOP has none) so FitFuel can " +
                    "remove resting calories from WHOOP's $total kcal, then sync again."
                null
            }
            else -> {
                val active = activeCalories(total, hours, bmr)
                notes += "WHOOP: $total kcal over ${String.format(Locale.US, "%.1f", hours)} h, " +
                    "minus about ${restingCalories(bmr, hours)} kcal resting = $active kcal burned through activity."
                if (summary.cycleInProgress) notes += "The WHOOP day is still in progress, so sync again later."
                active.toString()
            }
        }

        val extras = listOfNotNull(
            summary.strain?.let { "Strain ${String.format(Locale.US, "%.1f", it)}" },
            summary.recoveryScore?.let { "Recovery $it%" },
            summary.restingHeartRate?.let { "Resting HR $it bpm" }
        )
        if (extras.isNotEmpty()) notes += extras.joinToString(" · ") + "."

        return WhoopFieldUpdate(
            weight = weight,
            height = height,
            caloriesBurned = caloriesBurned,
            note = notes.joinToString(" ")
        )
    }
}
