package com.fitfuel.app.data.repository

import com.fitfuel.app.data.remote.WhoopApi
import com.fitfuel.app.data.remote.WhoopDailySummaryDto
import com.fitfuel.app.data.remote.WhoopStatusDto
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

// Hardware integration: backend responses map to clear connection states for the WHOOP card.
class RemoteWhoopRepositoryTest {
    private val deviceId = "3f8a2c4e-1b2d-4c5e-9f00-123456789abc"
    private val day = LocalDate.of(2026, 12, 10)

    private class FakeWhoopApi(
        var statusResponse: () -> WhoopStatusDto = { WhoopStatusDto(configured = true, connected = true) },
        var dailyResponse: () -> WhoopDailySummaryDto = { WhoopDailySummaryDto() }
    ) : WhoopApi {
        val seenDeviceIds = mutableListOf<String>()
        override suspend fun status(deviceId: String): WhoopStatusDto {
            seenDeviceIds += deviceId
            return statusResponse()
        }

        override suspend fun daily(deviceId: String, date: String): WhoopDailySummaryDto {
            seenDeviceIds += deviceId
            return dailyResponse()
        }

        override suspend fun disconnect(deviceId: String): WhoopStatusDto {
            seenDeviceIds += deviceId
            return WhoopStatusDto(configured = true, connected = false)
        }
    }

    private fun httpError(code: Int, body: String = "{}"): HttpException =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    private fun repository(api: WhoopApi) = RemoteWhoopRepository(api, deviceId, "http://10.0.2.2:8000/")

    @Test
    fun loginUrlPointsAtBackendWithDeviceId() {
        assertEquals(
            "http://10.0.2.2:8000/auth/whoop/login?device_id=$deviceId",
            repository(FakeWhoopApi()).loginUrl
        )
    }

    @Test
    fun statusMapsBackendFlags() = runBlocking {
        val api = FakeWhoopApi()
        assertEquals(WhoopConnection.Connected, repository(api).status())
        api.statusResponse = { WhoopStatusDto(configured = true, connected = false) }
        assertEquals(WhoopConnection.Disconnected, repository(api).status())
        api.statusResponse = { WhoopStatusDto(configured = false, connected = false) }
        assertEquals(WhoopConnection.NotConfigured, repository(api).status())
        assertEquals(listOf(deviceId, deviceId, deviceId), api.seenDeviceIds)
    }

    @Test
    fun unreachableBackendIsReportedAsUnavailable() = runBlocking {
        val api = FakeWhoopApi(statusResponse = { throw IOException("connection refused") })
        val status = repository(api).status()
        assertEquals(
            WhoopConnection.Unavailable("Can't reach the FitFuel backend. Make sure it is running."),
            status
        )
    }

    @Test
    fun dailySummaryMapsToDomain() = runBlocking {
        val api = FakeWhoopApi(dailyResponse = { WhoopDailySummaryDto(totalCalories = 2500, cycleHours = 24.5, weightKg = 80.4) })
        val result = repository(api).dailySummary(day) as WhoopSyncResult.Success
        assertEquals(day, result.summary.date)
        assertEquals(2500, result.summary.totalCalories)
        assertEquals(80.4, result.summary.weightKg!!, 0.0)
    }

    @Test
    fun dailySummaryErrorsMapToSyncResults() = runBlocking {
        val api = FakeWhoopApi(dailyResponse = { throw httpError(401) })
        assertEquals(WhoopSyncResult.NotConnected, repository(api).dailySummary(day))

        api.dailyResponse = { throw httpError(503) }
        assertEquals(WhoopSyncResult.NotConfigured, repository(api).dailySummary(day))

        api.dailyResponse = { throw httpError(502, "{\"detail\":\"WHOOP's rate limit was reached. Try again in a minute.\"}") }
        assertEquals(
            WhoopSyncResult.Failure("WHOOP's rate limit was reached. Try again in a minute."),
            repository(api).dailySummary(day)
        )
    }
}
