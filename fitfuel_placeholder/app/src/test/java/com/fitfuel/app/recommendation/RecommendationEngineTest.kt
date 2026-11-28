package com.fitfuel.app.recommendation

import com.fitfuel.app.model.DayEntry
import com.fitfuel.app.model.TagPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

// 195B Weeks 7-8 (v0.5.0): Local fallback tests guard recommendation behavior when FastAPI/OpenAI is unavailable.
class RecommendationEngineTest {
    @Test
    fun gainMusclePrefersProteinDenseMeals() {
        val day = DayEntry(
            goal = "Gain Muscle",
            calorieTarget = 2600,
            caloriesEaten = "1900",
            remainingCalories = 700,
            proteinTarget = 180,
            proteinEaten = "130",
            remainingProtein = 50
        )

        val result = RecommendationEngine.getRecommendations(day)

        assertEquals(3, result.size)
        assertEquals("filet_mignon", result.first().meal.id)
    }

    @Test
    fun strongNegativeTagIsFilteredWhenAlternativesExist() {
        val preferences = mapOf(
            "italian" to TagPreference(
                tag = "italian",
                affinityScore = -6,
                positiveSignals = 0,
                negativeSignals = 3,
                lastUpdatedEpochMillis = 0L
            )
        )
        val day = DayEntry(
            goal = "Maintain",
            calorieTarget = 2400,
            caloriesEaten = "1600",
            remainingCalories = 800,
            proteinTarget = 150,
            proteinEaten = "100",
            remainingProtein = 50
        )

        val result = RecommendationEngine.getRecommendations(day, preferences)

        assertEquals(3, result.size)
        assertFalse(result.any { "italian" in it.meal.tags })
    }
    @Test
    fun threeSlotsRespectHistoryAndStrongAffinity() {
        val preferences = mapOf("seafood" to 20, "rice" to 16, "savory" to 12, "sweet" to -12, "premium" to -8)
            .mapValues { (tag, score) -> TagPreference(tag, score, 1, 1, 0L) }
        val day = DayEntry(calorieTarget = 2200, proteinTarget = 120, remainingCalories = 650, remainingProtein = 40)
        val history = listOf("shrimp_skewers", "tuna_salad")
        val result = RecommendationEngine.getRecommendations(day, preferences, history)
        assertEquals(listOf("familiar", "personalized", "explore"), result.map { it.category })
        assertEquals("shrimp_skewers", result[0].meal.id)
        assertEquals(48, result[1].meal.tags.sumOf { preferences[it]?.affinityScore ?: 0 })
        assertFalse(result.any { "sweet" in it.meal.tags || "premium" in it.meal.tags })
        assertEquals(3, result.map { it.meal.id }.distinct().size)
        assertEquals("tuna_salad", RecommendationEngine.getRecommendations(day, preferences, history.reversed())[0].meal.id)
        assertFalse(RecommendationEngine.getRecommendations(day, preferences).any { it.category == "familiar" })
    }
}
