package com.fitfuel.app.ui.state

import com.fitfuel.app.model.WhoopDailySummary

enum class WhoopStatus { Unknown, NotConfigured, Disconnected, Connected, Unavailable }

// Hardware integration: WHOOP card state. pendingSync holds a fetched day until the Daily screen
// copies it into its fields; the user still reviews the values and taps Save Day.
data class WhoopUiState(
    val status: WhoopStatus = WhoopStatus.Unknown,
    val isBusy: Boolean = false,
    val message: String? = null,
    val pendingSync: WhoopDailySummary? = null
)
