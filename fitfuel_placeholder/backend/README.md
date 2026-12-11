# FitFuel FastAPI Backend — 195B Weeks 3–6

The backend receives the selected day's nutrition context and the Android app's persisted meal-tag preference profile. It filters the candidate catalog, asks OpenAI to rank exactly three existing meals, validates the returned IDs, and returns catalog-controlled calories/protein. If OpenAI is unavailable, the same preference-aware deterministic ranking runs on the backend.

## Setup

```bash
cd backend
python -m venv .venv
```

Windows PowerShell:

```powershell
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

macOS/Linux:

```bash
source .venv/bin/activate
pip install -r requirements.txt
test -f .env || cp .env.example .env
```

Add the server-side API key to `.env`:

```text
OPENAI_API_KEY=your_key_here
OPENAI_MODEL=gpt-5.6
OPENAI_ENABLED=true
```

## Run

```bash
python -m uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

Verify:

```text
http://127.0.0.1:8000/health
http://127.0.0.1:8000/docs
```

The Android emulator reaches this server through `http://10.0.2.2:8000/`.

## Personalization behavior

- Android sends `tagPreferences` containing affinity and feedback counts.
- Strongly disliked tags are filtered when at least three alternatives remain.
- Meals over the remaining calorie budget are filtered when at least three meals fit the budget.
- Nutrition/fitness-goal fit remains the primary ranking signal.
- Learned positive/negative tags adjust ranking after nutritional fit.
- OpenAI sees the same filtered candidate list and preference context as the deterministic fallback.

## Tests

```bash
pytest
```

Tests disable OpenAI calls and verify health, sample recommendations, goal-aware fallback ranking, positive tag personalization, and strong-dislike filtering.

## 195B Weeks 7-8 — v0.5.0 (2026-08-14)

- Recommendation service instances are reused for identical backend settings so the OpenAI HTTP client is not recreated for every request.
- API coverage now includes candidate-count validation, negative nutrition validation, exact/distinct catalog response contracts, and service-cache behavior.
- The backend test suite contains 9 tests and runs without an OpenAI key or billable request.

```bash
pytest
```

## Week 10 — v0.6.0

The archive already contains `backend/.env` with an empty key and `OPENAI_ENABLED=true`. Fill in your key and restart the server. No key is required for deterministic fallback. The settings loader now locates `.env` relative to the backend directory. The API request schema is unchanged: Love and Dislike update `tagPreferences` on the Android client, and the backend uses the new scores on the next request. The backend suite now includes a regression test for a saved tag transitioning from disliked to loved.


### v0.6.1 recommendation policy
The backend accepts optional `mealHistoryIds` ordered least recently shown first, along with `tagPreferences`. It selects distinct familiar, tag-weighted, and discovery meals in code, using nutrition/variety substitutions as needed. OpenAI provides explanations only; the returned `category` field labels each card. Start the updated server with the existing instructions above.

## Hardware integration — WHOOP

Optional WHOOP sign-in and daily sync. With `WHOOP_CLIENT_ID` and `WHOOP_CLIENT_SECRET` in `.env`, the backend adds:

- `GET /auth/whoop/login?device_id=…` and `GET /auth/whoop/callback`: the browser OAuth flow.
- `GET /api/v1/whoop/status`, `GET /api/v1/whoop/daily?date=YYYY-MM-DD`, `POST /api/v1/whoop/disconnect`: called by the Android app with the `X-FitFuel-Device` header.

Tokens are stored per device in `.whoop_tokens.json` (git-ignored) and refreshed automatically. Without credentials, the endpoints answer `503` with setup instructions, and everything else works as before. `tests/test_whoop.py` uses a fake WHOOP server, so `pytest` still needs no account or network. Full setup: [docs/whoop-integration.md](../../docs/whoop-integration.md).
