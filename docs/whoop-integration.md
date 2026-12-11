# WHOOP Integration

FitFuel can fill in **Calories Burned**, **Weight** and **Height** on the Daily screen from a
WHOOP strap. This is the first real wearable data source for the app. The custom BLE band in
[hardware-fitness-band-connectivity.md](hardware-fitness-band-connectivity.md) is still only a plan.

## How it works

WHOOP doesn't let third-party apps use its Bluetooth protocol, so FitFuel uses WHOOP's
official REST API (`https://developer.whoop.com`) through the FitFuel backend:

```text
Android app ──► FitFuel backend (FastAPI) ──► WHOOP API (OAuth 2.0)
  "Sync from WHOOP"   /api/v1/whoop/daily        /v2/cycle, /v2/cycle/{id}/recovery,
                                                 /v2/user/measurement/body
```

- The WHOOP **client secret and user tokens never reach the phone**. They stay on the backend,
  like the OpenAI key.
- FitFuel has no accounts, so each install creates a random device ID (stored in
  SharedPreferences) and sends it as the `X-FitFuel-Device` header. The backend keeps each
  device's WHOOP tokens in `backend/.whoop_tokens.json`. Git ignores that file, and it is
  written with owner-only permissions.
- Access tokens last about an hour. The backend requests the `offline` scope and refreshes
  tokens automatically. WHOOP rotates refresh tokens, so concurrent refreshes for one device
  are serialized.

### Calories: why the app subtracts resting energy

A WHOOP "day" (a *cycle*) runs from falling asleep to falling asleep. Its `kilojoule` value is
the energy spent in that whole period, which includes resting/basal energy. FitFuel's daily
target is already `BMR + Calories Burned ± goal adjustment`, so copying WHOOP's total straight
in would count resting energy twice.

When you sync, the app therefore enters:

```text
Calories Burned = WHOOP total kcal − BMR × (cycle hours ÷ 24)
```

BMR comes from the same Mifflin–St Jeor formula that FitFuel uses for the target. It needs
weight, height, age and sex. WHOOP supplies weight and height, but **age and sex are not in
WHOOP's API**, so enter your age before syncing. If the day is still in progress, the value
covers the day so far, and you can sync again later.

> WHOOP's API docs don't say whether `kilojoule` includes resting energy. In the first real
> sign-in (Dec 11, 2026), the synced day totals matched the calories shown in the WHOOP app,
> so `kilojoule` is the full day including resting energy, as this subtraction assumes.

## One-time setup

1. **Register a WHOOP app** at the WHOOP Developer Dashboard (developer.whoop.com):
   - Scopes: `read:cycles`, `read:recovery`, `read:body_measurement` (the backend also requests
     `offline`).
   - Redirect URL: `http://localhost:8000/auth/whoop/callback`. It must match
     `WHOOP_REDIRECT_URI` exactly. WHOOP accepts plain `http://localhost`, so no tunnel is
     needed on a computer or emulator.
   - Privacy policy URL: the dashboard asks for one. Use the repo's
     [PRIVACY.md](../PRIVACY.md). Its GitHub link only works once the branch that contains
     it has been pushed.
   - No webhooks.
   - New apps start in WHOOP's **Sandbox** tier, which allows up to 10 WHOOP members. That is
     enough for the team, and no approval is needed.
2. **Add the credentials** to `fitfuel_placeholder/backend/.env`:

   ```text
   WHOOP_CLIENT_ID=...
   WHOOP_CLIENT_SECRET=...
   WHOOP_REDIRECT_URI=http://localhost:8000/auth/whoop/callback
   ```

3. **Restart the backend.** `GET /health` now reports `"whoopConfigured": true`.

## Connecting from the app

### Android emulator

The WHOOP sign-in ends in the emulator's browser at `WHOOP_REDIRECT_URI`. To let the emulator's
`localhost:8000` reach the backend on your computer, run once per emulator boot:

```bash
adb reverse tcp:8000 tcp:8000
```

Then, on the **Daily** screen: **Connect WHOOP** → sign in to WHOOP → "WHOOP connected" →
go back to FitFuel. The card switches to **Sync from WHOOP**. Pick a day, tap Sync, check
the filled-in values, and tap **Save Day**.

### Physical phone

Set `backend.baseUrl` in `local.properties` (see the main README). The phone's browser must
also reach `WHOOP_REDIRECT_URI`. The simplest option is an https tunnel URL registered in the
WHOOP dashboard and set in `.env`.

## Backend endpoints

| Method | Path | Used by | Purpose |
|---|---|---|---|
| GET | `/auth/whoop/login?device_id=…` | Browser | Redirects to WHOOP sign-in with a single-use `state` (10 min) |
| GET | `/auth/whoop/callback` | WHOOP redirect | Exchanges the code for tokens and shows a "connected" page |
| GET | `/api/v1/whoop/status` | App | `{configured, connected}` for this device |
| GET | `/api/v1/whoop/daily?date=YYYY-MM-DD` | App | One WHOOP day: `totalCalories`, `cycleHours`, `strain`, `recoveryScore`, `restingHeartRate`, `weightKg`, `heightCm`, `message` |
| POST | `/api/v1/whoop/disconnect` | App | Revokes access at WHOOP (best effort) and deletes local tokens |

The `/api/v1/whoop/*` endpoints require the `X-FitFuel-Device` header. Errors: `401` means not
connected or WHOOP access expired (connect again), `503` means WHOOP isn't configured on the
backend, and `502` means a WHOOP API problem, including rate limits (100 requests/min and
10,000/day by default).

**Choosing the cycle for a date:** the WHOOP cycle that contains local noon of that date,
using the cycle's own `timezone_offset`. If none does, the cycle that overlaps the date most
is used.

## Tests

- Backend: `tests/test_whoop.py` runs the full OAuth flow, token refresh and rotation, the
  retry after a 401, rate limits, cycle selection and unit conversion against a fake WHOOP
  server. It needs no WHOOP account or network access.
- Android (JVM): `WhoopDayMapperTest` covers the resting-energy subtraction and field updates.
  `RemoteWhoopRepositoryTest` covers how backend errors map to app states.

## Limits

- Verified against the real WHOOP API on Dec 11, 2026 (Sandbox app). Sign-in, the token
  exchange (form-encoded `client_id`/`client_secret`), and daily data all worked, and the
  numbers matched the WHOOP app. That test called the backend directly in a desktop browser.
  Connecting from the Android app itself (emulator with `adb reverse`, or a phone) has not
  been tried yet.
- Tokens are stored in a local JSON file, which is fine for a class prototype. A hosted
  deployment would need a database, real user accounts and HTTPS.
- WHOOP has no webhook for cycles, so the app pulls data when you tap Sync.
