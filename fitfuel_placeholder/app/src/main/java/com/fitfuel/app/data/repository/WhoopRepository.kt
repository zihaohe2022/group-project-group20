package com.fitfuel.app.data.repository

import com.fitfuel.app.data.remote.WhoopApi
import com.fitfuel.app.data.remote.toDomain
import com.fitfuel.app.model.WhoopDailySummary
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

// Hardware integration: where this install stands with WHOOP, as reported by the backend.
sealed interface WhoopConnection {
    data object Connected : WhoopConnection
    data object Disconnected : WhoopConnection
    data object NotConfigured : WhoopConnection
    data class Unavailable(val message: String) : WhoopConnection
}

sealed interface WhoopSyncResult {
    data class Success(val summary: WhoopDailySummary) : WhoopSyncResult
    data object NotConnected : WhoopSyncResult
    data object NotConfigured : WhoopSyncResult
    data class Failure(val message: String) : WhoopSyncResult
}

// Hardware integration: repository boundary keeps WHOOP networking out of the ViewModel and UI.
interface WhoopRepository {
    // Opened in the browser; the backend redirects to WHOOP's sign-in page.
    val loginUrl: String
    suspend fun status(): WhoopConnection
    suspend fun dailySummary(date: LocalDate): WhoopSyncResult
    suspend fun disconnect(): WhoopConnection
}

class RemoteWhoopRepository(
    private val api: WhoopApi,
    private val deviceId: String,
    backendBaseUrl: String
) : WhoopRepository {
    override val loginUrl: String =
        backendBaseUrl.trimEnd('/') + "/auth/whoop/login?device_id=" + URLEncoder.encode(deviceId, "UTF-8")

    override suspend fun status(): WhoopConnection = try {
        val status = api.status(deviceId)
        when {
            !status.configured -> WhoopConnection.NotConfigured
            status.connected -> WhoopConnection.Connected
            else -> WhoopConnection.Disconnected
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        WhoopConnection.Unavailable(describe(error))
    }

    override suspend fun dailySummary(date: LocalDate): WhoopSyncResult = try {
        WhoopSyncResult.Success(api.daily(deviceId, date.toString()).toDomain(date))
    } catch (error: CancellationException) {
        throw error
    } catch (error: HttpException) {
        when (error.code()) {
            401 -> WhoopSyncResult.NotConnected
            503 -> WhoopSyncResult.NotConfigured
            else -> WhoopSyncResult.Failure(describe(error))
        }
    } catch (error: Exception) {
        WhoopSyncResult.Failure(describe(error))
    }

    override suspend fun disconnect(): WhoopConnection = try {
        val status = api.disconnect(deviceId)
        if (status.configured) WhoopConnection.Disconnected else WhoopConnection.NotConfigured
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        WhoopConnection.Unavailable(describe(error))
    }

    private fun describe(error: Exception): String = when (error) {
        is HttpException -> backendDetail(error) ?: "The FitFuel backend returned HTTP ${error.code()}."
        is IOException -> "Can't reach the FitFuel backend. Make sure it is running."
        else -> "WHOOP sync failed. Please try again."
    }

    // FastAPI puts a readable reason in {"detail": "..."}.
    private fun backendDetail(error: HttpException): String? = try {
        val body = error.response()?.errorBody()?.string().orEmpty()
        JsonParser.parseString(body).asJsonObject.get("detail")?.takeIf { it.isJsonPrimitive }?.asString
    } catch (ignored: Exception) {
        null
    }
}
