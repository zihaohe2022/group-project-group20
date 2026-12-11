package com.fitfuel.app.data.local

import android.content.Context
import java.util.UUID

// Hardware integration: FitFuel has no accounts, so each install gets a random ID that the backend
// uses to keep this device's WHOOP connection separate from others.
object DeviceIdentity {
    private const val PREFS_NAME = "fitfuel_device"
    private const val KEY_DEVICE_ID = "device_id"

    @Synchronized
    fun get(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_DEVICE_ID, null)?.let { return it }
        val deviceId = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        return deviceId
    }
}
