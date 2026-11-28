package com.fitfuel.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

// 195B Week 10 recommendation revision: store actual eaten meal IDs, not inferred tag history.
@Entity(tableName = "meal_history")
data class MealHistoryEntity(
    @PrimaryKey val mealId: String,
    val lastRecommendedOrder: Long = 0L
)
