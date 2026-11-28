package com.fitfuel.app.recommendation

import com.fitfuel.app.data.DemoMeals
import com.fitfuel.app.model.DayEntry
import com.fitfuel.app.model.Meal
import com.fitfuel.app.model.RecommendedMeal
import com.fitfuel.app.model.TagPreference
import kotlin.math.abs

object RecommendationEngine {

    // 195B Week 10 recommendation revision: mirror the FastAPI three-slot policy offline.
    fun getRecommendations(
        dayEntry: DayEntry?,
        preferences: Map<String, TagPreference> = emptyMap(),
        mealHistoryIds: List<String> = emptyList()
    ): List<RecommendedMeal> {
        val normalized = preferences.values.associateBy { it.tag.trim().lowercase() }
        val meals = filterCandidates(DemoMeals.all, dayEntry, normalized).distinctBy { it.id }
        val complete = dayEntry?.calorieTarget != null && dayEntry.proteinTarget != null
        val calories = dayEntry?.remainingCalories ?: dayEntry?.calorieTarget?.minus(dayEntry.caloriesEaten.toIntOrNull() ?: 0)
        val protein = dayEntry?.remainingProtein ?: dayEntry?.proteinTarget?.minus(dayEntry.proteinEaten.toIntOrNull() ?: 0)
        val chosen = mutableListOf<RecommendedMeal>()
        fun tags(meal: Meal) = meal.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        fun affinity(meal: Meal) = tags(meal).sumOf { normalized[it]?.affinityScore ?: 0 }
        fun nutrition(meal: Meal): Double = if (complete) scoreMeal(meal, (calories ?: 0).coerceAtLeast(0), (protein ?: 0).coerceAtLeast(0), dayEntry?.goal ?: "Maintain", emptyMap()) else 0.0
        fun pool(): List<Meal> {
            val unused = meals.filter { meal -> chosen.none { it.meal.id == meal.id } }
            val safe = unused.filter { meal -> tags(meal).none { (normalized[it]?.affinityScore ?: 0) <= -4 } }.ifEmpty { unused }
            return if (complete && calories != null) safe.filter { it.calories <= calories.coerceAtLeast(0) }.ifEmpty { safe } else safe
        }
        fun best(options: List<Meal>, comparator: Comparator<Meal>): Meal = options.sortedBy { it.id }.maxWithOrNull(comparator)!!
        fun add(meal: Meal, category: String) {
            val matched = tags(meal).filter { (normalized[it]?.affinityScore ?: 0) > 0 }.sortedWith(compareByDescending<String> { normalized[it]?.affinityScore ?: 0 }.thenBy { it })
            val unknown = (tags(meal) - normalized.keys).sorted()
            var reason = when (category) {
                "familiar" -> "Previously saved as eaten; rotated from your meal history."
                "personalized" -> "Matches ${matched.joinToString()}; net tag affinity +${affinity(meal)}."
                "explore" -> "Not saved before; unlearned tags: ${unknown.joinToString()}."
                "variety" -> "Variety pick; no stronger eligible discovery option remains."
                else -> "Nutrition/availability match; no separate eligible familiar or positive-affinity pick for this slot."
            }
            if (complete && calories != null && meal.calories > calories.coerceAtLeast(0)) reason += " Above the remaining calorie budget."
            if (tags(meal).any { (normalized[it]?.affinityScore ?: 0) <= -4 }) reason += " Contains a disliked tag; limited alternatives remain."
            chosen.add(RecommendedMeal(meal, reason, category))
        }
        val available = pool().associateBy { it.id }
        val familiar = mealHistoryIds.firstNotNullOfOrNull { available[it] }
        if (familiar != null) add(familiar, "familiar")
        val preferred = best(pool(), compareBy<Meal> { affinity(it) }.thenBy { nutrition(it) })
        add(preferred, if (affinity(preferred) > 0) "personalized" else "nutrition")
        if (familiar == null) add(best(pool(), compareBy<Meal> { nutrition(it) }.thenBy { affinity(it) }), "nutrition")
        val novel = best(pool(), compareBy<Meal> { it.id !in mealHistoryIds }.thenBy { (tags(it) - normalized.keys).size }.thenBy { affinity(it) }.thenBy { nutrition(it) })
        add(novel, if (novel.id !in mealHistoryIds && (tags(novel) - normalized.keys).isNotEmpty()) "explore" else "variety")
        return chosen
    }

    // 195B Weeks 5-6: Filtering respects explicit negative feedback first and hard calorie fit when enough alternatives exist.
    private fun filterCandidates(
        meals: List<Meal>,
        dayEntry: DayEntry?,
        preferences: Map<String, TagPreference>
    ): List<Meal> {
        val stronglyDislikedTags = preferences.values
            .filter { it.affinityScore <= -4 }
            .map { it.tag }
            .toSet()

        val preferenceSafeMeals = meals.filter { meal ->
            meal.tags.none { it.lowercase() in stronglyDislikedTags }
        }
        val preferenceFiltered = if (preferenceSafeMeals.size >= 3) preferenceSafeMeals else meals

        val caloriesLeft = dayEntry?.remainingCalories
            ?: dayEntry?.calorieTarget?.minus(dayEntry.caloriesEaten.toIntOrNull() ?: 0)

        if (dayEntry?.calorieTarget != null && dayEntry.proteinTarget != null && caloriesLeft != null) {
            val withinBudget = preferenceFiltered.filter { it.calories <= caloriesLeft.coerceAtLeast(0) }
            if (withinBudget.size >= 3) return withinBudget
        }

        return preferenceFiltered
    }

    private fun scoreMeal(
        meal: Meal,
        caloriesLeft: Int,
        proteinLeft: Int,
        goal: String,
        // 195B Weeks 5-6: Learned affinity adjusts ranking only after nutrition-fit scoring has been applied.
        preferences: Map<String, TagPreference>
    ): Double {
        var score = 0.0

        val calorieGap = abs(caloriesLeft - meal.calories)
        score += 300.0 - calorieGap.toDouble()

        when {
            meal.calories <= caloriesLeft -> score += 120.0
            else -> score -= 100.0
        }

        val proteinSupport = meal.protein.coerceAtMost(proteinLeft.coerceAtLeast(0))
        score += proteinSupport * 6.0

        when (goal) {
            "Lose Weight" -> {
                score -= meal.calories * 0.25
                score += meal.protein * 4.0
                if ("lower-calorie" in meal.tags) score += 45.0
            }
            "Gain Muscle" -> {
                score += meal.protein * 8.0
                score += meal.calories * 0.08
                if ("high-protein" in meal.tags) score += 60.0
            }
            else -> {
                score += meal.protein * 5.0
            }
        }

        // 195B Weeks 5-6: Positive tags boost similar meals while negative tags reduce their rank without overriding hard filters.
        score += meal.tags.sumOf { tag ->
            preferences[tag.lowercase()]?.affinityScore ?: 0
        } * 25.0

        return score
    }

}
