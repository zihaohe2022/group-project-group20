# FitFuel — Week 10 recommendation revision (v0.6.1)

# Kit
- AGP 8.9.2
- Kotlin 2.1.20
- Jetpack Compose
- Gradle 8.11.1 (use Android Studio’s configured installation or an installed Gradle 8.11.1; the supplied archive lacks the wrapper launcher scripts/JAR)
- JDK 17, Android SDK 35 (compile/target), minimum Android API 24
- Python 3.11+ and pip for the backend
- Alpha (Android app + local FastAPI backend)

# Usage
- Import, exclude folders when prompted by Android Studio
- Let Gradle sync
- If this is your first time using Android Studio, set up an emulator (recommend using Medium Phone API 36)
- Build automatically, then run
- Cold Booting the emulator is safe, but do not wipe emulator data or uninstall the app if you want Room data to persist between runs.

# Immediate future plans 
- Optimize app background usage 
- Bug fixing and seeking common crashes
- Hardware implementation


# 195B Weeks 1-2 Persistence
- Room stores each saved `DayEntry` in the on-device SQLite database.
- `FitFuelViewModel` exposes Room-backed state to every Compose screen.
- `DayEntryRepository` separates UI state from database implementation details.
- Saving a recommended meal updates the selected day through the repository.

# 195B Weeks 3-4 Backend and GPT Integration
- A Python FastAPI service now exposes `/health` and `/api/v1/recommendations`.
- The OpenAI API key remains in `backend/.env`; it is never stored in the Android app.
- OpenAI Structured Outputs returns explanations for exactly three selected meal IDs (as of v0.6.1).
- Calories, protein, tags, names, and images remain controlled by the Android meal catalog.
- Retrofit and OkHttp connect the recommendation screen to the local backend.
- If the backend or OpenAI is unavailable, FitFuel falls back to deterministic local ranking.

## Start the backend (Week 10)

The backend is optional for local recommendations but must be running to use FastAPI and OpenAI. Open the `fitfuel_placeholder` project in Android Studio and select **View → Tool Windows → Terminal**. The commands below assume the terminal starts in the Android project directory.

### Windows PowerShell — first-time setup

1. Enter the backend directory:

```powershell
cd backend
```

2. Create and activate a Python virtual environment (skip creation if `.venv` already exists):

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
```

If PowerShell blocks activation, run `Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass` in the same terminal and retry activation.

3. Install the backend dependencies:

```powershell
python -m pip install -r requirements.txt
```

4. Configure the environment. The Week 10 distribution includes a blank-key `.env` and `.env.example`. If `.env` is missing (for example, after a clean Git clone), create it without overwriting an existing file:

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
notepad .env
```

Set the following variables in `backend/.env`:

```dotenv
OPENAI_API_KEY=
OPENAI_MODEL=gpt-5.6
OPENAI_ENABLED=true
```

Paste your own API key after `OPENAI_API_KEY=`. Obtain a key at https://platform.openai.com/api-keys. The default model is the project's existing configuration; use a model available to your API project. An API key and appropriate API billing/access are required for live OpenAI ranking, not for fallback mode. Leave the key empty or set `OPENAI_ENABLED=false` for deterministic backend recommendations. Never commit a populated `.env`; only `.env.example` should be tracked. The backend-relative settings path locates the file even if the shell working directory changes.

5. Start FastAPI:

```powershell
python -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

Keep this terminal running while using FitFuel. Stop it with `Ctrl+C`. Restart it after changing `.env` because the settings and service are cached.

### Windows PowerShell — subsequent sessions

From `fitfuel_placeholder`:

```powershell
cd backend
.\.venv\Scripts\Activate.ps1
python -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

No dependency reinstallation is needed unless requirements change.

### macOS/Linux

From `fitfuel_placeholder`:

```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
python -m pip install -r requirements.txt
test -f .env || cp .env.example .env
```

Edit `.env` with the variables described above, then start the server:

```bash
python -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

### Verify the backend and use it from Android

- Open http://127.0.0.1:8000/health on the host computer. Expected fields are `status`, `openaiConfigured`, and `model`.
- Open http://127.0.0.1:8000/docs for interactive FastAPI documentation, including `POST /api/v1/recommendations`.
- `openaiConfigured: true` means OpenAI is enabled and a nonempty key was loaded; it does not prove credentials, model access, or billing are valid.
- The standard Android emulator reaches the host server through `http://10.0.2.2:8000/`, configured by `BACKEND_BASE_URL` in `app/build.gradle.kts`. Do not use `127.0.0.1` as the emulator's backend URL.
- For a physical phone on the same LAN, change `BACKEND_BASE_URL` to the computer's LAN address (for example, `http://192.168.1.20:8000/`), allow the connection through the host firewall, and rebuild the app. Use trusted networks for local development; production deployments should use HTTPS.
- Run the app, save a complete Daily entry, open Recommendations and manually refresh. A day without complete nutrition data may display sample meals without making an OpenAI request.

| Source label | Meaning |
|---|---|
| `openai` | FastAPI selected three deterministic slots; OpenAI returned explanations. |
| `backend_fallback` | FastAPI responded using its deterministic ranking because OpenAI is unavailable, disabled, or failed. |
| `android_fallback` | Android could not successfully use the backend response and ranked meals locally. |
| `sample` | Complete daily nutrition data is unavailable; sample meals are returned. |

### Troubleshooting

- `python` is not recognized: install Python 3.11+ and enable its PATH option; on Windows, `py -3` may also launch Python.
- `No module named uvicorn`: activate `.venv` and run `python -m pip install -r requirements.txt`.
- `android_fallback`: check that the host `/health` works, then try `http://10.0.2.2:8000/health` in the emulator browser. Confirm the configured URL and port, check firewall/network settings, and refresh recommendations. Inspect Logcat and the Uvicorn terminal if the request still fails.
- `backend_fallback`: check `.env`, `OPENAI_ENABLED`, model access, API billing, and the server logs. Restart the backend after configuration changes. Do not share API keys in logs or screenshots.
- `sample`: save a complete Daily entry and refresh recommendations.
- Port 8000 already in use: stop the conflicting process or use a different port and update `BACKEND_BASE_URL` to match.

## Test the backend

With the virtual environment activated, from `backend/`:

```bash
python -m pytest tests -v
```

The tests do not require an API key or billable OpenAI calls. See `TESTING.md` for Android tests and manual checks.

# 195B Weeks 5-6 Tag Personalization
- Room now stores a persistent affinity score for each normalized meal tag.
- Saving a recommended meal records positive signals for that meal's tags.
- Choosing **Not for me** records negative signals and immediately re-ranks recommendations.
- The User page shows the strongest learned positive tags and their signal counts.
- Recommendation requests send the learned tag profile to FastAPI alongside calorie/protein context.
- As of v0.6.1, the deterministic selector enforces the three recommendation slots; GPT only explains the selected meals.
- Strongly disliked tags are filtered when at least three acceptable alternatives remain.
- The database includes a version 1 → 2 migration, so existing saved daily entries are retained.

# 195B Weeks 7-8 Testing and Responsiveness
- Added JVM tests for nutrition calculations and local recommendation ranking.
- Added instrumented Room tests for daily entries and tag preferences.
- Added Compose end-to-end persistence coverage across Activity recreation.
- Expanded FastAPI validation/contract tests; 9 tests passed at the Weeks 7–8 milestone.
- Automatic recommendation loads now deduplicate unchanged requests; manual refresh bypasses the cache.
- Backend recommendation service/OpenAI client is reused for identical settings.
- Calendar and User-page derived work is memoized; recommendation list items have stable keys/content types.
- Existing recommendation cards remain visible during refresh with a progress indicator.
- Critical Compose controls now expose stable semantics tags for automated testing.

See `WEEKS_7_8.md` and `TESTING.md` for the detailed test matrix and run instructions.

# 195B Week 10 — v0.6.0 (2026-11-28)
- Preserves the Week 9 startup splash screen and the existing Room database/schema.
- Adds a solid red (`#B71C1C`) secondary accent to the active navigation button, calendar, and saved-tag controls while retaining the existing primary palette.
- Replaces the wrapped navigation buttons with a single horizontally scrollable row. Swipe the row if all four buttons do not fit; page swiping still works.
- User → **Saved Meal Tags** lists all tags learned through saved meals, including neutral and negative scores. **Dislike** subtracts 4 points; **Love** adds 4 points. Saving a meal still adds 2 to each tag, and rejecting a meal still subtracts 2. Scores remain between -20 and +20.
- Tag feedback is persisted through Room, does not alter logged food totals, and is included in subsequent recommendation requests. Changed recommendation contexts invalidate cached results and replace stale requests.
- The distribution includes a blank `backend/.env` as well as `.env.example`; paste your key into `.env` and restart the backend. The file is ignored by Git. The configured model remains `gpt-5.6`; use an API model your project has access to if needed.

See `WEEK_10.md` for the change summary and quick demonstration; see `TESTING.md` for regression checks.

## Week 10 recommendation revision — v0.6.1 (2026-11-28)

- Three distinct recommendation slots: familiar (actual saved meal IDs, least recently shown first), personalized (highest eligible net tag score, nutrition tiebreaker), and explore (uneaten meals with unlearned tags). Nutrition/variety substitutions are labeled honestly when a slot cannot be filled. No full daily targets: same selection policy, no GPT request.
- Room schema v3 adds `meal_history` with a non-destructive v2-to-v3 migration. Existing daily totals and tag affinities are retained; past meal IDs cannot be reconstructed and history begins with subsequent Save as eaten actions. Saving a meal records the ID alongside the day totals. Rotation persists across restarts and advances on completed fresh recommendations, not cached views.
- FastAPI and Android fallback use the same selection policy; OpenAI only explains preselected meals, cannot replace or reorder them. Negative tags at or below -4 are avoided when alternatives exist; calorie-fit candidates are preferred, and above-budget comparisons are labeled.
- Normalized seafood, rice, and savory tags and added Garlic Shrimp Rice Bowl, Lemon Cod and Rice, and Ginger Chicken Rice Bowl to the demo catalog (26 meals; approximate demo nutrition).
- Card categories and reasons are visible; includes the missing Compose Color import correction.
- Upgrade both Android and backend together. Preserve an existing local `backend/.env` when copying files; the included blank template is not a real key. Stop and restart Uvicorn after replacing backend source. Do not uninstall or clear storage if retaining existing tag scores.

**Version history addition:** v0.6.1 — 2026-11-28 — deterministic three-slot recommendation policy, persisted meal-history rotation, improved catalog tags, explanations, and regression coverage.
