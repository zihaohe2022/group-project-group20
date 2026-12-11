package com.fitfuel.app.domain

import com.fitfuel.app.model.WhoopDailySummary
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Hardware integration: WHOOP totals include resting energy, so only activity reaches "Calories Burned".
class WhoopDayMapperTest {
    private val day = LocalDate.of(2026, 12, 10)

    @Test
    fun bmrMatchesExistingCalorieTargetMath() {
        assertEquals(1805, NutritionCalculator.calculateBmr(80, 180, 25, "Male"))
        assertNull(NutritionCalculator.calculateBmr(80, 180, null, "Male"))
    }

    @Test
    fun activeCaloriesSubtractsRestingEnergyForTheCycleLength() {
        // 1805 kcal/day BMR over a 24.5 h cycle is about 1843 kcal resting.
        assertEquals(657, WhoopDayMapper.activeCalories(totalCalories = 2500, cycleHours = 24.5, bmr = 1805))
        // Partway through today: 12.5 h of resting energy (about 940 kcal).
        assertEquals(255, WhoopDayMapper.activeCalories(totalCalories = 1195, cycleHours = 12.5, bmr = 1805))
    }

    @Test
    fun activeCaloriesNeverGoNegative() {
        assertEquals(0, WhoopDayMapper.activeCalories(totalCalories = 500, cycleHours = 24.0, bmr = 1805))
    }

    @Test
    fun syncFillsWeightHeightAndActiveCalories() {
        val update = WhoopDayMapper.toFieldUpdate(
            summary = WhoopDailySummary(
                date = day,
                cycleHours = 24.5,
                totalCalories = 2500,
                strain = 12.3,
                recoveryScore = 64,
                weightKg = 80.4,
                heightCm = 180
            ),
            currentWeight = "",
            currentHeight = "",
            age = "25",
            sex = "Male"
        )

        assertEquals("80", update.weight)
        assertEquals("180", update.height)
        assertEquals("657", update.caloriesBurned)
        assertTrue(update.note.contains("2500 kcal"))
        assertTrue(update.note.contains("Recovery 64%"))
    }

    @Test
    fun typedWeightAndHeightAreKeptWhenWhoopHasNone() {
        val update = WhoopDayMapper.toFieldUpdate(
            summary = WhoopDailySummary(date = day, cycleHours = 24.0, totalCalories = 2305),
            currentWeight = "80",
            currentHeight = "180",
            age = "25",
            sex = "Male"
        )

        assertNull(update.weight)
        assertNull(update.height)
        assertEquals("500", update.caloriesBurned)
    }

    @Test
    fun missingAgeLeavesCaloriesForTheUserAndExplainsWhy() {
        val update = WhoopDayMapper.toFieldUpdate(
            summary = WhoopDailySummary(date = day, cycleHours = 24.0, totalCalories = 2500, weightKg = 80.0, heightCm = 180),
            currentWeight = "",
            currentHeight = "",
            age = "",
            sex = "Male"
        )

        assertEquals("80", update.weight)
        assertNull(update.caloriesBurned)
        assertTrue(update.note.contains("Enter your age"))
    }

    @Test
    fun unscoredDayKeepsCaloriesAndPassesOnWhoopMessage() {
        val update = WhoopDayMapper.toFieldUpdate(
            summary = WhoopDailySummary(
                date = day,
                cycleHours = 24.0,
                totalCalories = null,
                message = "WHOOP hasn't scored this day yet (pending score)."
            ),
            currentWeight = "80",
            currentHeight = "180",
            age = "25",
            sex = "Male"
        )

        assertNull(update.caloriesBurned)
        assertTrue(update.note.contains("pending score"))
    }
}
