package com.fitfuel.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fitfuel.app.domain.NutritionCalculator
import com.fitfuel.app.domain.WhoopDayMapper
import com.fitfuel.app.model.DayEntry
import com.fitfuel.app.model.TagPreference
import com.fitfuel.app.ui.RecommendationScreen
import com.fitfuel.app.ui.WhoopCard
import com.fitfuel.app.ui.state.FitFuelViewModel
import com.fitfuel.app.ui.state.WhoopUiState
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.safeDrawingPadding

@OptIn(ExperimentalFoundationApi::class)
class MainActivity : ComponentActivity() {
    // 195B Weeks 1-2: Activity state is now provided by a lifecycle-aware ViewModel.
    private val fitFuelViewModel: FitFuelViewModel by viewModels {
        FitFuelViewModel.Factory(
            (application as FitFuelApplication).dayEntryRepository,
            // 195B Weeks 3-4: ViewModel receives the FastAPI/OpenAI recommendation repository.
            (application as FitFuelApplication).recommendationRepository,
            // 195B Weeks 5-6: ViewModel receives persistent tag-preference storage for personalization.
            (application as FitFuelApplication).tagPreferenceRepository,
            // Hardware integration: WHOOP connection and daily sync.
            (application as FitFuelApplication).whoopRepository
        )
    }

    // Hardware integration: re-check WHOOP when the user comes back from the sign-in browser.
    override fun onResume() {
        super.onResume()
        fitFuelViewModel.refreshWhoopStatus()
    }

    private fun openWhoopSignIn() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fitFuelViewModel.whoopLoginUrl)))
        } catch (error: ActivityNotFoundException) {
            Toast.makeText(this, "No browser available to sign in to WHOOP.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        setContent {
            // 195B Week 10 (v0.6.0): Keep the existing primary palette and add a solid red secondary accent.
            MaterialTheme(colorScheme = lightColorScheme(
                secondary = Color(0xFFB71C1C),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFFFDAD6),
                onSecondaryContainer = Color(0xFF410002)
            )) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    // 195B Weeks 1-2: Room-backed state is collected safely with the Activity lifecycle.
                    val uiState by fitFuelViewModel.uiState.collectAsStateWithLifecycle()
                    val whoopState by fitFuelViewModel.whoopState.collectAsStateWithLifecycle()
                    val today = remember { LocalDate.now() }
                    val pagerState = rememberPagerState(pageCount = { 4 })
                    val scope = rememberCoroutineScope()

                    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        TopNavigationBar(
                            currentPage = pagerState.currentPage,
                            onNavigate = { page ->
                                scope.launch { pagerState.animateScrollToPage(page) }
                            }
                        )

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            when (page) {
                                0 -> DailyCalculationScreen(
                                    selectedDate = uiState.selectedDate,
                                    savedEntry = uiState.dayEntries[uiState.selectedDate],
                                    onSaveEntry = fitFuelViewModel::saveDay,
                                    whoopState = whoopState,
                                    onConnectWhoop = ::openWhoopSignIn,
                                    onSyncWhoop = fitFuelViewModel::syncWhoop,
                                    onDisconnectWhoop = fitFuelViewModel::disconnectWhoop,
                                    onCheckWhoop = fitFuelViewModel::refreshWhoopStatus,
                                    onWhoopSyncApplied = fitFuelViewModel::onWhoopSyncApplied
                                )

                                1 -> CalendarScreen(
                                    today = today,
                                    selectedDate = uiState.selectedDate,
                                    displayedMonth = uiState.displayedMonth,
                                    entries = uiState.dayEntries,
                                    onPreviousMonth = fitFuelViewModel::showPreviousMonth,
                                    onNextMonth = fitFuelViewModel::showNextMonth,
                                    onSelectDate = { date ->
                                        fitFuelViewModel.selectDate(date)
                                        scope.launch { pagerState.animateScrollToPage(0) }
                                    }
                                )

                                2 -> RecommendationScreen(
                                    isActive = pagerState.settledPage == 2,
                                    selectedDateLabel = uiState.selectedDate.toString(),
                                    currentEntry = uiState.dayEntries[uiState.selectedDate],
                                    // 195B Weeks 3-4: GPT recommendation state and refresh action are owned by the ViewModel.
                                    recommendationState = uiState.recommendationState,
                                    // 195B Weeks 5-6: Recommendation UI receives learned tags and explicit feedback actions.
                                    tagPreferences = uiState.tagPreferences,
                                    onRequestRecommendations = {
                                        fitFuelViewModel.loadRecommendations(
                                            uiState.dayEntries[uiState.selectedDate]
                                        )
                                    },
                                    // 195B Weeks 7-8 (v0.5.0): Manual refresh bypasses the recommendation cache while automatic recompositions reuse unchanged results.
                                    onRefreshRecommendations = {
                                        fitFuelViewModel.loadRecommendations(
                                            uiState.dayEntries[uiState.selectedDate],
                                            forceRefresh = true
                                        )
                                    },
                                    onSaveMealAsEaten = fitFuelViewModel::saveMealAsEaten,
                                    onDismissRecommendation = fitFuelViewModel::dismissMealRecommendation
                                )

                                3 -> UserStatsScreen(
                                    today = today,
                                    entries = uiState.dayEntries,
                                    // 195B Weeks 5-6: User page now displays learned preference tags from Room.
                                    tagPreferences = uiState.tagPreferences,
                                    // 195B Week 10: Individual saved tags can be reinforced or disliked retrospectively.
                                    onTagFeedback = fitFuelViewModel::recordTagFeedback
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// 195B Week 10: One compact, horizontally scrollable navigation row instead of wrapping tabs.
@Composable
fun TopNavigationBar(
    currentPage: Int,
    onNavigate: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .testTag("top_navigation_row"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavButton("Daily", currentPage == 0) { onNavigate(0) }
            NavButton("Calendar", currentPage == 1) { onNavigate(1) }
            NavButton("Recommend", currentPage == 2) { onNavigate(2) }
            NavButton("User", currentPage == 3) { onNavigate(3) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.secondary, thickness = 2.dp)
    }
}

@Composable
fun NavButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val modifier = Modifier.testTag("nav_${text.lowercase()}")
    val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier,
            contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            )
        ) { Text(text, maxLines = 1, softWrap = false) }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            contentPadding = padding
        ) { Text(text, maxLines = 1, softWrap = false) }
    }
}

@Composable
fun DailyCalculationScreen(
    selectedDate: LocalDate,
    savedEntry: DayEntry?,
    onSaveEntry: (DayEntry) -> Unit,
    // Hardware integration: WHOOP card state and actions; defaults keep the screen usable without WHOOP.
    whoopState: WhoopUiState = WhoopUiState(),
    onConnectWhoop: () -> Unit = {},
    onSyncWhoop: () -> Unit = {},
    onDisconnectWhoop: () -> Unit = {},
    onCheckWhoop: () -> Unit = {},
    onWhoopSyncApplied: (String) -> Unit = {}
) {
    var weight by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("") }
    var age by remember { mutableStateOf("") }
    var caloriesBurned by remember { mutableStateOf("") }
    var caloriesEaten by remember { mutableStateOf("") }
    var proteinEaten by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("Maintain") }
    var sex by remember { mutableStateOf("Male") }

    LaunchedEffect(selectedDate, savedEntry) {
        weight = savedEntry?.weight ?: ""
        height = savedEntry?.height ?: ""
        age = savedEntry?.age ?: ""
        caloriesBurned = savedEntry?.caloriesBurned ?: ""
        caloriesEaten = savedEntry?.caloriesEaten ?: ""
        proteinEaten = savedEntry?.proteinEaten ?: ""
        goal = savedEntry?.goal ?: "Maintain"
        sex = savedEntry?.sex ?: "Male"
    }

    // Hardware integration: copy a fetched WHOOP day into the fields. Nothing is saved until Save Day.
    LaunchedEffect(whoopState.pendingSync, selectedDate) {
        val sync = whoopState.pendingSync ?: return@LaunchedEffect
        if (sync.date != selectedDate) return@LaunchedEffect
        val update = WhoopDayMapper.toFieldUpdate(
            summary = sync,
            currentWeight = weight,
            currentHeight = height,
            age = age,
            sex = sex
        )
        update.weight?.let { weight = it }
        update.height?.let { height = it }
        update.caloriesBurned?.let { caloriesBurned = it }
        onWhoopSyncApplied(update.note)
    }

    val calorieTarget = calculateCalories(
        weight = weight.toIntOrNull(),
        height = height.toIntOrNull(),
        age = age.toIntOrNull(),
        burned = caloriesBurned.toIntOrNull(),
        goal = goal,
        sex = sex
    )

    val proteinTarget = calculateProtein(weight = weight.toIntOrNull(), goal = goal)
    val remainingCalories = calorieTarget?.minus(caloriesEaten.toIntOrNull() ?: 0)
    val remainingProtein = proteinTarget?.minus(proteinEaten.toIntOrNull() ?: 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "FitFuel", style = MaterialTheme.typography.headlineMedium)
        Text(text = "Selected Day: $selectedDate", style = MaterialTheme.typography.titleMedium)

        WhoopCard(
            state = whoopState,
            onConnect = onConnectWhoop,
            onSync = onSyncWhoop,
            onDisconnect = onDisconnectWhoop,
            onCheckAgain = onCheckWhoop
        )

        // 195B Weeks 7-8 (v0.5.0): Input semantics tags support repeatable UI automation without depending on visible label parsing.
        NumberField("Weight (kg)", weight, "input_weight") { weight = it }
        NumberField("Height (cm)", height, "input_height") { height = it }
        NumberField("Age", age, "input_age") { age = it }
        NumberField("Calories Burned Today", caloriesBurned, "input_calories_burned") { caloriesBurned = it }
        NumberField("Calories Eaten Today", caloriesEaten, "input_calories_eaten") { caloriesEaten = it }
        NumberField("Protein Eaten Today (g)", proteinEaten, "input_protein_eaten") { proteinEaten = it }

        SexSelector(selected = sex, onSelect = { sex = it })
        GoalSelector(selected = goal, onSelect = { goal = it })

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Daily Calorie Target", style = MaterialTheme.typography.titleMedium)
                Text(text = calorieTarget?.toString() ?: "Enter all values", style = MaterialTheme.typography.headlineSmall)

                Spacer(modifier = Modifier.height(8.dp))

                Text(text = "Remaining Calories", style = MaterialTheme.typography.titleMedium)
                Text(text = remainingCalories?.toString() ?: "Enter calories eaten", style = MaterialTheme.typography.headlineSmall)

                Spacer(modifier = Modifier.height(12.dp))

                Text(text = "Daily Protein Target (g)", style = MaterialTheme.typography.titleMedium)
                Text(text = proteinTarget?.toString() ?: "Enter weight", style = MaterialTheme.typography.headlineSmall)

                Spacer(modifier = Modifier.height(8.dp))

                Text(text = "Remaining Protein (g)", style = MaterialTheme.typography.titleMedium)
                Text(text = remainingProtein?.toString() ?: "Enter protein eaten", style = MaterialTheme.typography.headlineSmall)
            }
        }

        Button(
            onClick = {
                onSaveEntry(
                    DayEntry(
                        weight = weight,
                        height = height,
                        age = age,
                        caloriesBurned = caloriesBurned,
                        caloriesEaten = caloriesEaten,
                        proteinEaten = proteinEaten,
                        sex = sex,
                        goal = goal,
                        calorieTarget = calorieTarget,
                        remainingCalories = remainingCalories,
                        proteinTarget = proteinTarget,
                        remainingProtein = remainingProtein
                    )
                )
            },
            // 195B Weeks 7-8 (v0.5.0): Save action has a stable test hook for the persistence end-to-end scenario.
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_day")
        ) {
            Text("Save Day")
        }
    }
}

//Extremely basic calendar screen implementation. Stores today's date, user selected day, and days where info is recorded. -Eric

@Composable
fun CalendarScreen(
    today: LocalDate,
    selectedDate: LocalDate,
    displayedMonth: YearMonth,
    entries: Map<LocalDate, DayEntry>,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    // 195B Weeks 7-8 (v0.5.0): Calendar cells are reused until the displayed month changes, reducing repeated date allocation during recomposition.
    val days = remember(displayedMonth) { buildCalendarCells(displayedMonth) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(text = "Calendar", style = MaterialTheme.typography.headlineMedium)

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onPreviousMonth) { Text("< Prev") }
            Text(
                text = "${displayedMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${displayedMonth.year}",
                style = MaterialTheme.typography.titleLarge
            )
            TextButton(onClick = onNextMonth) { Text("Next >") }
        }

        Spacer(modifier = Modifier.height(8.dp))
        WeekHeader()
        Spacer(modifier = Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(7),
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(days) { date ->
                if (date == null) {
                    Box(modifier = Modifier.aspectRatio(1f))
                } else {
                    CalendarDayCell(
                        date = date,
                        isToday = date == today,
                        isSelected = date == selectedDate,
                        hasSavedEntry = entries.containsKey(date),
                        onClick = { onSelectDate(date) }
                    )
                }
            }
        }
    }
}

//handles the User screen -Zihao

@Composable
fun UserStatsScreen(
    today: LocalDate,
    entries: Map<LocalDate, DayEntry>,
    // 195B Weeks 5-6: User statistics include the preference profile learned from recommendation feedback.
    tagPreferences: Map<String, TagPreference>,
    onTagFeedback: (String, Boolean) -> Unit
) {
    // 195B Weeks 7-8 (v0.5.0): Aggregate statistics are memoized so unrelated UI state changes do not repeatedly rescan every saved day.
    val savedDays = remember(entries) { entries.keys.sorted() }
    val firstDate = remember(savedDays) { savedDays.firstOrNull() }
    val daysElapsed = remember(firstDate, today) {
        if (firstDate != null) ChronoUnit.DAYS.between(firstDate, today).toInt() else 0
    }
    val totalCaloriesBurned = remember(entries) { entries.values.sumOf { it.caloriesBurned.toIntOrNull() ?: 0 } }
    val totalCaloriesEaten = remember(entries) { entries.values.sumOf { it.caloriesEaten.toIntOrNull() ?: 0 } }
    val totalProteinTarget = remember(entries) { entries.values.sumOf { it.proteinTarget ?: 0 } }
    val totalProteinEaten = remember(entries) { entries.values.sumOf { it.proteinEaten.toIntOrNull() ?: 0 } }
    // 195B Week 10: Positive signal history identifies tags from saved meals, even after a dislike.
    // Keep all such tags editable, in stable alphabetical order, including neutral/negative affinities.
    val savedTags = remember(tagPreferences) {
        tagPreferences.values
            .filter { it.positiveSignals > 0 }
            .sortedBy { it.tag }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 195B Weeks 7-8 (v0.5.0): Screen-level semantics tag supports end-to-end navigation assertions.
            .testTag("user_stats_screen")
            // 195B Weeks 5-6: Preference rows can extend the User page, so the screen now scrolls on smaller devices.
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "User Stats", style = MaterialTheme.typography.headlineMedium)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Days Since Start: $daysElapsed", style = MaterialTheme.typography.titleMedium)
                Text("Journey Start Date: ${firstDate ?: "No data yet"}")
                Text("Saved Days: ${entries.size}")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cumulative Calories Burned: $totalCaloriesBurned", style = MaterialTheme.typography.titleMedium)
                Text("Cumulative Calories Eaten: $totalCaloriesEaten", style = MaterialTheme.typography.titleMedium)
                Text("Cumulative Protein Target (g): $totalProteinTarget", style = MaterialTheme.typography.titleMedium)
                Text("Cumulative Protein Eaten (g): $totalProteinEaten", style = MaterialTheme.typography.titleMedium)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved Meal Tags", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.secondary)
                if (savedTags.isEmpty()) {
                    Text("No saved meal tags yet. Save a recommended meal to build your preferences.")
                } else {
                    Text("Adjust your preferences after eating. Love (+4) or Dislike (-4) changes future recommendations, not nutrition totals.",
                        style = MaterialTheme.typography.bodySmall)
                    savedTags.forEach { preference ->
                        HorizontalDivider()
                        SavedTagRow(preference, onTagFeedback)
                    }
                }
            }
        }
    }
}

// 195B Week 10: Explicit per-tag feedback is separate from meal consumption.
@Composable
private fun SavedTagRow(
    preference: TagPreference,
    onTagFeedback: (String, Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val score = preference.affinityScore
        Text("#${preference.tag}", style = MaterialTheme.typography.titleSmall)
        Text(
            text = "Score: $score  •  +${preference.positiveSignals} / -${preference.negativeSignals} signals",
            modifier = Modifier.testTag("tag_score_${preference.tag}"),
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onTagFeedback(preference.tag, false) },
                enabled = score > -20,
                modifier = Modifier.testTag("tag_dislike_${preference.tag}"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
            ) { Text("Dislike") }
            Button(
                onClick = { onTagFeedback(preference.tag, true) },
                enabled = score < 20,
                modifier = Modifier.testTag("tag_love_${preference.tag}"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) { Text("Love") }
        }
    }
}

@Composable
fun WeekHeader() {
    val days = listOf(
        DayOfWeek.SUNDAY,
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
        DayOfWeek.SATURDAY
    )

    Row(modifier = Modifier.fillMaxWidth()) {
        days.forEach { day ->
            Text(
                text = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

//Basic calendar screen placeholder UI template. -Eric

@Composable
fun CalendarDayCell(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    hasSavedEntry: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = when {
        isSelected -> MaterialTheme.colorScheme.secondary
        isToday -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color(0xFFF5F5F5)
    }

    val textColor = if (isSelected) Color.White else Color.Black
    val borderColor = if (isToday) MaterialTheme.colorScheme.secondary else Color.LightGray

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.medium)
            .background(backgroundColor)
            .border(1.dp, borderColor, MaterialTheme.shapes.medium)
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = date.dayOfMonth.toString(), color = textColor, style = MaterialTheme.typography.bodyLarge)

            if (hasSavedEntry) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(
                            color = if (isSelected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.secondary,
                            shape = MaterialTheme.shapes.small
                        )
                        .align(Alignment.End)
                )
            }
        }
    }
}

//text fields for numerical inputs (age, weight, etc) -Eric

@Composable
fun NumberField(
    label: String,
    value: String,
    // 195B Weeks 7-8 (v0.5.0): Each numeric field exposes a stable ID for Compose UI tests.
    testTag: String,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> onChange(input.filter { it.isDigit() }) },
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        singleLine = true
    )
}

//user selects their sex here, this will change BMR calculations -Eric

@Composable
fun SexSelector(
    selected: String,
    onSelect: (String) -> Unit
) {
    val options = listOf("Male", "Female")

    Column {
        Text(text = "Sex", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                Button(
                    onClick = { onSelect(option) },
                    colors = if (option == selected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors()
                ) {
                    Text(option)
                }
            }
        }
    }
}

//fitness goal handling, basic three button select for some basic options for now -Eric

@Composable
fun GoalSelector(
    selected: String,
    onSelect: (String) -> Unit
) {
    val goals = listOf("Lose Weight", "Maintain", "Gain Muscle")

    Column {
        Text(text = "Goal", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            goals.forEach { goal ->
                Button(
                    onClick = { onSelect(goal) },
                    colors = if (goal == selected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors()
                ) {
                    Text(goal)
                }
            }
        }
    }
}

//Basic caloric and protein goal calculation with sex selector. Using Mifflin-St Jeor equation. -Eric

// 195B Weeks 7-8 (v0.5.0): Existing call sites delegate to a pure domain calculator that is covered by JVM unit tests.
fun calculateCalories(
    weight: Int?,
    height: Int?,
    age: Int?,
    burned: Int?,
    goal: String,
    sex: String
): Int? = NutritionCalculator.calculateCalories(weight, height, age, burned, goal, sex)

fun calculateProtein(
    weight: Int?,
    goal: String
): Int? = NutritionCalculator.calculateProtein(weight, goal)

//handles the calendar cells on the calendar screen. -Zihao

fun buildCalendarCells(month: YearMonth): List<LocalDate?> {
    val firstDay = month.atDay(1)
    val daysInMonth = month.lengthOfMonth()
    val startOffset = firstDay.dayOfWeek.value % 7

    val cells = mutableListOf<LocalDate?>()
    repeat(startOffset) { cells.add(null) }
    for (day in 1..daysInMonth) {
        cells.add(month.atDay(day))
    }
    return cells
}
