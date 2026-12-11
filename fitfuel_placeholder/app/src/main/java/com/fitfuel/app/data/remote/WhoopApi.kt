package com.fitfuel.app.data.remote

import com.fitfuel.app.model.WhoopDailySummary
import java.time.LocalDate
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

// Hardware integration: random per-install ID that the backend uses to find this device's WHOOP tokens.
const val FITFUEL_DEVICE_HEADER = "X-FitFuel-Device"

// Hardware integration: FitFuel backend endpoints for WHOOP. The app never talks to WHOOP directly,
// so the WHOOP client secret and user tokens stay on the backend.
interface WhoopApi {
    @GET("api/v1/whoop/status")
    suspend fun status(@Header(FITFUEL_DEVICE_HEADER) deviceId: String): WhoopStatusDto

    @GET("api/v1/whoop/daily")
    suspend fun daily(
        @Header(FITFUEL_DEVICE_HEADER) deviceId: String,
        @Query("date") date: String
    ): WhoopDailySummaryDto

    @POST("api/v1/whoop/disconnect")
    suspend fun disconnect(@Header(FITFUEL_DEVICE_HEADER) deviceId: String): WhoopStatusDto
}

// Defaults keep Gson-created instances safe when the backend omits a field.
data class WhoopStatusDto(
    val configured: Boolean = false,
    val connected: Boolean = false
)

data class WhoopDailySummaryDto(
    val date: String? = null,
    val cycleId: Long? = null,
    val scoreState: String? = null,
    val cycleInProgress: Boolean? = null,
    val cycleHours: Double? = null,
    val totalCalories: Int? = null,
    val strain: Double? = null,
    val averageHeartRate: Int? = null,
    val recoveryScore: Int? = null,
    val restingHeartRate: Int? = null,
    val weightKg: Double? = null,
    val heightCm: Int? = null,
    val message: String? = null
)

fun WhoopDailySummaryDto.toDomain(requestedDate: LocalDate): WhoopDailySummary = WhoopDailySummary(
    date = requestedDate,
    cycleInProgress = cycleInProgress ?: false,
    cycleHours = cycleHours,
    totalCalories = totalCalories,
    strain = strain,
    recoveryScore = recoveryScore,
    restingHeartRate = restingHeartRate,
    weightKg = weightKg,
    heightCm = heightCm,
    message = message
)
