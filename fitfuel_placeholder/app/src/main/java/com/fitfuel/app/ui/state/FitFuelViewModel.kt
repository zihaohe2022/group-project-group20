package com.fitfuel.app.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fitfuel.app.data.repository.DayEntryRepository
import com.fitfuel.app.data.repository.RecommendationRepository
import com.fitfuel.app.data.repository.TagPreferenceRepository
import com.fitfuel.app.data.repository.WhoopConnection
import com.fitfuel.app.data.repository.WhoopRepository
import com.fitfuel.app.data.repository.WhoopSyncResult
import com.fitfuel.app.model.DayEntry
import com.fitfuel.app.model.Meal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

// 195B Weeks 1-2: ViewModel owns navigation state and coordinates repository writes.
class FitFuelViewModel(
    private val repository: DayEntryRepository,
    // 195B Weeks 3-4: Recommendation requests are delegated through a backend-aware repository.
    private val recommendationRepository: RecommendationRepository,
    // 195B Weeks 5-6: Preference learning is isolated behind its own persistence repository.
    private val tagPreferenceRepository: TagPreferenceRepository,
    // Hardware integration: WHOOP connection and daily sync through the FitFuel backend.
    private val whoopRepository: WhoopRepository
) : ViewModel() {
    private val selectedDate = MutableStateFlow(LocalDate.now())
    // Hardware integration: kept apart from uiState so WHOOP network calls never block Room updates.
    private val _whoopState = MutableStateFlow(WhoopUiState())
    val whoopState: StateFlow<WhoopUiState> = _whoopState.asStateFlow()
    val whoopLoginUrl: String get() = whoopRepository.loginUrl
    private var whoopStatusJob: Job? = null
    private var whoopSyncJob: Job? = null
    private val displayedMonth = MutableStateFlow(YearMonth.now())
    // 195B Weeks 3-4: Separate flow prevents network loading from blocking Room updates.
    private val recommendationState = MutableStateFlow(RecommendationUiState())

    // 195B Weeks 7-8 (v0.5.0): Request keys prevent identical automatic recommendation calls after harmless recompositions.
    private var lastRecommendationRequestKey: RecommendationRequestKey? = null
    // 195B Week 10: Track in-flight requests so changed tag context cannot be overwritten by a stale result.
    private var recommendationJob: Job? = null
    private var activeRecommendationRequestKey: RecommendationRequestKey? = null

    val uiState = combine(
        repository.entries,
        selectedDate,
        displayedMonth,
        recommendationState,
        // 195B Weeks 5-6: Room preference updates recompose the User screen and future recommendation context.
        tagPreferenceRepository.preferences
    ) { entries, date, month, recommendations, preferences ->
        FitFuelUiState(
            selectedDate = date,
            displayedMonth = month,
            dayEntries = entries,
            // 195B Weeks 5-6: Preference state is part of the single immutable UI state snapshot.
            tagPreferences = preferences,
            recommendationState = recommendations
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FitFuelUiState()
    )

    fun selectDate(date: LocalDate) {
        recommendationJob?.cancel()
        activeRecommendationRequestKey = null
        selectedDate.value = date
        displayedMonth.value = YearMonth.from(date)
        // 195B Weeks 3-4: A different day requires a fresh recommendation context.
        recommendationState.value = RecommendationUiState()
        // 195B Weeks 7-8 (v0.5.0): Date changes invalidate the cached recommendation request signature.
        lastRecommendationRequestKey = null
        // Hardware integration: a WHOOP day fetched for another date must not land on this one.
        val syncWasRunning = whoopSyncJob?.isActive == true
        whoopSyncJob?.cancel()
        _whoopState.update {
            it.copy(isBusy = if (syncWasRunning) false else it.isBusy, pendingSync = null, message = null)
        }
    }

    // Hardware integration: called on launch and whenever the app returns from the WHOOP sign-in browser.
    fun refreshWhoopStatus() {
        if (whoopStatusJob?.isActive == true || whoopSyncJob?.isActive == true) return
        whoopStatusJob = viewModelScope.launch {
            val connection = whoopRepository.status()
            _whoopState.update { current ->
                current.copy(
                    status = connection.toStatus(),
                    message = (connection as? WhoopConnection.Unavailable)?.message
                        ?: current.message.takeIf { current.status != WhoopStatus.Unavailable }
                )
            }
        }
    }

    // Hardware integration: fetches the selected day; the Daily screen applies it and the user saves.
    fun syncWhoop() {
        if (whoopSyncJob?.isActive == true) return
        // A sync also answers "am I connected?", so it replaces any status check in flight.
        whoopStatusJob?.cancel()
        val date = selectedDate.value
        _whoopState.update { it.copy(isBusy = true, message = null) }
        whoopSyncJob = viewModelScope.launch {
            val result = whoopRepository.dailySummary(date)
            if (date != selectedDate.value) return@launch
            _whoopState.update { current ->
                when (result) {
                    is WhoopSyncResult.Success -> current.copy(
                        status = WhoopStatus.Connected,
                        isBusy = false,
                        pendingSync = result.summary
                    )
                    WhoopSyncResult.NotConnected -> current.copy(
                        status = WhoopStatus.Disconnected,
                        isBusy = false,
                        message = "WHOOP isn't connected. Tap Connect WHOOP to sign in."
                    )
                    WhoopSyncResult.NotConfigured -> current.copy(
                        status = WhoopStatus.NotConfigured,
                        isBusy = false,
                        message = null
                    )
                    is WhoopSyncResult.Failure -> current.copy(isBusy = false, message = result.message)
                }
            }
        }
    }

    fun onWhoopSyncApplied(note: String) {
        _whoopState.update { it.copy(pendingSync = null, message = note) }
    }

    fun disconnectWhoop() {
        whoopStatusJob?.cancel()
        whoopSyncJob?.cancel()
        _whoopState.update { it.copy(isBusy = true, message = null, pendingSync = null) }
        // Uses the status job so changing the selected day (which cancels syncs) can't interrupt it.
        whoopStatusJob = viewModelScope.launch {
            val connection = whoopRepository.disconnect()
            _whoopState.update {
                it.copy(
                    status = connection.toStatus(),
                    isBusy = false,
                    message = (connection as? WhoopConnection.Unavailable)?.message ?: "WHOOP disconnected."
                )
            }
        }
    }

    private fun WhoopConnection.toStatus(): WhoopStatus = when (this) {
        WhoopConnection.Connected -> WhoopStatus.Connected
        WhoopConnection.Disconnected -> WhoopStatus.Disconnected
        WhoopConnection.NotConfigured -> WhoopStatus.NotConfigured
        is WhoopConnection.Unavailable -> WhoopStatus.Unavailable
    }

    fun showPreviousMonth() {
        displayedMonth.value = displayedMonth.value.minusMonths(1)
    }

    fun showNextMonth() {
        displayedMonth.value = displayedMonth.value.plusMonths(1)
    }

    fun saveDay(entry: DayEntry) {
        val date = selectedDate.value
        viewModelScope.launch {
            repository.save(date, entry)
        }
    }

    fun saveMealAsEaten(meal: Meal) {
        val date = selectedDate.value
        viewModelScope.launch {
            // 195B Weeks 5-6: Accepted recommendations strengthen each associated tag before the day totals refresh.
            tagPreferenceRepository.recordSavedMeal(meal)
            repository.addMeal(date, meal)
        }
    }

    // 195B Weeks 5-6: Explicit rejection records negative tag signals.
    fun dismissMealRecommendation(meal: Meal) {
        viewModelScope.launch {
            tagPreferenceRepository.recordDismissedMeal(meal)
            // The active Recommendation screen observes the updated Room preferences and requests a new ranking.
        }
    }

    // 195B Week 10: Edit one tag without adding a meal or changing its nutritional totals.
    fun recordTagFeedback(tag: String, loved: Boolean) {
        viewModelScope.launch {
            tagPreferenceRepository.recordTagFeedback(tag, loved)
            // The request signature includes the updated affinity and signal counts, so returning
            // to Recommendations automatically loads a fresh ranking rather than reusing stale data.
        }
    }

    // 195B Weeks 3-4: Loads GPT-ranked meals from FastAPI and exposes fallback status to the UI.
    fun loadRecommendations(dayEntry: DayEntry?, forceRefresh: Boolean = false) {
        val date = selectedDate.value
        viewModelScope.launch {
            val preferences = tagPreferenceRepository.currentPreferences()
            if (date != selectedDate.value) return@launch
            val requestKey = buildRecommendationRequestKey(date, dayEntry, preferences)
            // 195B Week 10: Reuse identical requests, but cancel an older request when the input changes.
            if (recommendationJob?.isActive == true && requestKey == activeRecommendationRequestKey) return@launch
            if (!forceRefresh && recommendationJob?.isActive != true &&
                requestKey == lastRecommendationRequestKey && recommendationState.value.recommendations.isNotEmpty()) return@launch
            recommendationJob?.cancel()
            activeRecommendationRequestKey = requestKey
            recommendationJob = viewModelScope.launch {
                try {
                    refreshRecommendations(date, dayEntry, preferences, requestKey)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    recommendationState.value = recommendationState.value.copy(
                        isLoading = false,
                        message = "Recommendation refresh failed. Please try again."
                    )
                }
            }
        }
    }

    // 195B Weeks 5-6: Shared refresh path keeps normal loads and feedback-triggered personalization consistent.
    private suspend fun refreshRecommendations(
        date: LocalDate,
        dayEntry: DayEntry?,
        preferences: Map<String, com.fitfuel.app.model.TagPreference>,
        // 195B Weeks 7-8 (v0.5.0): Successful results record the exact nutrition/preference context used for cache reuse.
        requestKey: RecommendationRequestKey
    ) {
        recommendationState.value = recommendationState.value.copy(
            isLoading = true,
            message = null
        )

        val result = recommendationRepository.getRecommendations(
            date = date,
            dayEntry = dayEntry,
            preferences = preferences,
            mealHistoryIds = repository.mealHistoryIds()
        )
        // Rotation advances only for a fresh, completed recommendation result (not cached UI recompositions).
        result.recommendations.firstOrNull { it.category == "familiar" }?.let {
            repository.markFamiliarShown(it.meal.id)
        }
        recommendationState.value = RecommendationUiState(
            recommendations = result.recommendations,
            isLoading = false,
            source = result.source,
            message = result.message
        )
        // 195B Weeks 7-8 (v0.5.0): Cache is updated only after a complete repository result is available.
        lastRecommendationRequestKey = requestKey
    }

    // 195B Weeks 7-8 (v0.5.0): Compact immutable signature detects meaningful nutrition or preference changes without retaining mutable maps.
    private fun buildRecommendationRequestKey(
        date: LocalDate,
        dayEntry: DayEntry?,
        preferences: Map<String, com.fitfuel.app.model.TagPreference>
    ): RecommendationRequestKey = RecommendationRequestKey(
        date = date,
        dayEntry = dayEntry,
        preferenceSignature = preferences.values
            .sortedBy { it.tag }
            .map { "${it.tag}:${it.affinityScore}:${it.positiveSignals}:${it.negativeSignals}" }
    )

    // 195B Weeks 7-8 (v0.5.0): Private cache model keeps network optimization internal to the ViewModel.
    private data class RecommendationRequestKey(
        val date: LocalDate,
        val dayEntry: DayEntry?,
        val preferenceSignature: List<String>
    )

    // 195B Weeks 1-2: Manual factory avoids adding a dependency-injection framework.
    class Factory(
        private val repository: DayEntryRepository,
        // 195B Weeks 3-4: Factory now receives both persistence and recommendation dependencies.
        private val recommendationRepository: RecommendationRepository,
        // 195B Weeks 5-6: Factory also receives persistent preference-learning storage.
        private val tagPreferenceRepository: TagPreferenceRepository,
        // Hardware integration: WHOOP repository for the Daily screen's sync card.
        private val whoopRepository: WhoopRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(FitFuelViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return FitFuelViewModel(repository, recommendationRepository, tagPreferenceRepository, whoopRepository) as T
        }
    }
}
