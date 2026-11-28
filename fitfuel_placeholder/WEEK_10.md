# FitFuel — Week 10 (v0.6.0)

Base: supplied `fitfuel_week9_11-28-26.zip`. The startup splash assets, application ID, existing SDK/dependency versions and Room schema v2 are unchanged. Generated caches, IDE-local settings, build outputs and machine-specific SDK paths are excluded from this distribution.

## Changes

| Feature | Implementation |
|---|---|
| Red secondary accent | `MainActivity.kt`: Material 3 secondary color #B71C1C; selected tab, divider, calendar and tag buttons use it. `RecommendationScreen.kt` uses secondary accent/tint. |
| Single navigation row | `TopNavigationBar` uses a horizontally scrollable `Row`; existing page navigation and pager remain. |
| Saved meal tag feedback | `UserStatsScreen` displays every tag with positive signal history. `SavedTagRow` provides Love and Dislike plus live scores. |
| Room persistence | `TagPreferenceDao.recordTagFeedback`, `TagPreferenceRepository`, `OfflineTagPreferenceRepository` and `FitFuelViewModel.recordTagFeedback` update only the selected existing saved tag. No schema migration. |
| Recommendation refresh | `RecommendationScreen` observes preference context when active; the ViewModel deduplicates identical requests and cancels obsolete requests. Existing request DTO/backend/local ranking support the same affinity score. |
| Backend configuration | Blank-key `backend/.env` and `.env.example`, Git ignore rules, backend-relative settings path. |

## Feedback rules

| Action | Affinity change |
|---|---:|
| Save as eaten | +2 to every meal tag |
| Not for me | -2 to every meal tag |
| User: Love | +4 to the selected saved tag |
| User: Dislike | -4 to the selected saved tag |

Every accepted feedback action increments the corresponding positive/negative signal count. Scores are clamped to [-20, 20]. The matching action is disabled at its bound; the opposite action remains available. Previously rejected-only tags are not displayed as saved tags. Love and Dislike do not change calories/protein or create a meal record. Nutrition constraints and existing dislike filtering are unchanged.

## Run (Windows PowerShell)

Open `fitfuel_placeholder` in Android Studio. Use the existing AGP 8.9.2, Gradle 8.11.1, Kotlin 2.1.20, JDK 17 and SDK 35. The source archive did not include wrapper launch scripts/JAR; use Android Studio's configured Gradle installation or an installed Gradle 8.11.1.

In the project terminal:

```powershell
cd backend
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -r requirements.txt
notepad .env
```

Paste your API key after `OPENAI_API_KEY=` and leave `OPENAI_ENABLED=true`. Save the file and run:

```powershell
python -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

Open http://127.0.0.1:8000/health to verify startup. The Android emulator uses http://10.0.2.2:8000/. Keep the terminal running. The server returns fallback results when no key is provided; to exercise OpenAI, save a complete Daily entry and refresh Recommendations. A configured key does not by itself prove API access or billing availability.

## Demo

1. Cold start to show the splash and red secondary highlights.
2. Navigate using the single row.
3. Save a meal as eaten; go to User → Saved Meal Tags.
4. Dislike a newly saved tag (+2 → -2). Love it (-2 → +2). Show unchanged nutrition totals and the persistent score after restart.
5. Return to Recommendations and show that the updated tag context is used for ranking.

## Validation

- FastAPI: 10 tests passed, including the new retrospective feedback ranking test.
- Blank-key settings and `/health` verified using FastAPI TestClient.
- Added Room and Compose regression tests for tag controls and scrollable navigation. Android compilation and emulator tests were not executed in this environment because the Android SDK and Gradle installation are unavailable.
