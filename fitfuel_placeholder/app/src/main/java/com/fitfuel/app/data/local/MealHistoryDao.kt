package com.fitfuel.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

// 195B Week 10 recommendation revision: persistent least-recently-shown rotation.
@Dao
interface MealHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun recordMeal(meal: MealHistoryEntity)

    @Query("SELECT mealId FROM meal_history ORDER BY lastRecommendedOrder ASC, mealId ASC")
    suspend fun orderedMealIds(): List<String>

    @Query("UPDATE meal_history SET lastRecommendedOrder = (SELECT COALESCE(MAX(lastRecommendedOrder), 0) + 1 FROM meal_history) WHERE mealId = :mealId")
    suspend fun markRecommended(mealId: String)
}
