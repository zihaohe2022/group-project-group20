## Test layers

| Layer | Location | Purpose |
|---|---|---|
| JVM nutrition unit tests | `app/src/test/.../NutritionCalculatorTest.kt` | Verify BMR, goal adjustments, protein targets, and missing-input behavior. |
| JVM recommendation tests | `app/src/test/.../RecommendationEngineTest.kt` | Verify local fallback ranking and disliked-tag filtering. |
| Room DAO/repository tests | `app/src/androidTest/.../data/local/` | Verify SQLite-backed day persistence, tag preferences, and save-recommended-meal total updates. |
| Compose end-to-end | `app/src/androidTest/.../FitFuelEndToEndTest.kt` | Verify Daily input is saved to Room, displayed in User Stats, and survives Activity recreation. |
| Backend API tests | `backend/tests/` | Verify health, request validation, goal/preference ranking, response contracts, and service caching. |

## Backend tests

```bash
cd backend
pytest
```

Expected v0.6.0 result: **10 passing tests** with OpenAI disabled in the test configuration, so no billable API request is required.

## Android JVM tests

Run from Android Studio, or from a generated Gradle wrapper:

```bash
./gradlew testDebugUnitTest
```

## Android instrumented tests

Start an emulator/device first, then run:

```bash
./gradlew connectedDebugAndroidTest
```

The Compose suite verifies that all four primary navigation buttons can be reached by scrolling the single row, then clears its test database, enters sample Daily values, saves them, checks User Stats, recreates `MainActivity`, and verifies the Room-backed values remain available.

## Manual regression checklist

- Save multiple dates and confirm calendar saved-day indicators remain after app restart.
- Confirm User Stats totals match the sum of persisted daily values.
- Open Recommendations with the backend stopped and verify Android local fallback still returns meals.
- Start the backend without an OpenAI key and verify `backend_fallback` is reported.
- Enable an OpenAI key and verify `openai` is reported when the API call succeeds.
- Save a meal and verify positive tags appear on User Stats and influence later rankings.
- Choose **Not for me** repeatedly and verify strongly disliked tags are excluded when enough alternatives exist.
- Press **Refresh Recommendations** and confirm existing cards remain visible while the progress indicator is shown.

## Week 10 regression checks

- Cold-start the app and confirm the existing splash appears. Verify the selected navigation button is red and the four buttons are in one horizontal row; scroll the row if needed.
- Save a recommended meal and open User → Saved Meal Tags. For a new tag, the initial score is +2.
- Tap Dislike: the score becomes -2, and the tag remains visible. Tap Love: the score returns to +2. Verify other tags and the day's nutrition totals do not change.
- Restart the app and check the score persists. Verify repeated feedback clamps scores to -20/+20 and the opposite action remains available.
- Return to Recommendations with a complete Daily entry. Verify that the new preference context is used by FastAPI or Android fallback. With at least three acceptable alternatives, scores of -4 or less exclude meals with the strongly disliked tag.
- Run the added `TagPreferenceDaoTest` and `FitFuelEndToEndTest` cases on the emulator. The backend regression `test_retrospective_feedback_changes_rank` verifies that a previously saved, disliked tag is filtered and that restoring positive affinity changes rank.
- The backend tests were executed for this distribution (10 passed). Android build and instrumented tests require an Android SDK/Gradle environment and were not executed in the packaging environment.


## v0.6.1 regression checks

- Backend: `python -m pytest -q` from `backend/` covers the three slots, strong tag weights, sample behavior, no history, neutral learned tags, and mocked OpenAI attempts to replace/reorder selections.
- Android: upgrade without uninstalling, verify existing day totals and tags, save at least two different eligible meals, then refresh twice and verify the familiar slot rotates. Test with the server stopped and with OpenAI disabled; the same policy should apply. Give seafood/rice/savory high weights and sweet/premium negative weights, with adequate remaining calories. Verify the highest eligible net affinity appears in the personalized slot.
- Android migration/Room and full emulator tests require Android Studio/SDK.
