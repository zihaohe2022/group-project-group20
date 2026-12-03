# FitFuel v0.6.1 — Week 10 recommendation revision

## Why change
The previous GPT prompt advised tag weights but did not enforce a dedicated affinity-weighted slot. Room saved totals and tag scores but not meal IDs.

## Selection policy
1. Familiar: select the least-recently recommended eligible saved meal ID.
2. Personalized: maximize net tag affinity among remaining eligible meals; break ties by nutrition fit.
3. Explore: prefer uneaten meals, then more unlearned tags, affinity, and nutrition fit. A known zero-score tag is not unlearned.

Strong dislikes (<= -4) are avoided where alternatives remain. Calorie fit is preferred, and over-budget options are marked. When no history is eligible, use an additional nutrition match; when no novel tags remain, label the third slot Variety. All three IDs are distinct. No daily targets: apply the same policy without calling GPT.

OpenAI returns explanations for fixed selections only. Invalid IDs or API errors cause the same deterministic selections to be returned as backend_fallback. Android fallback mirrors the selection policy.

## Persistence
Room schema 3 adds meal_history(mealId, lastRecommendedOrder), with non-destructive migration from schema 2. Old daily totals and tag affinities remain, but old individual eaten meal identities were not recorded and cannot be recovered. Save as eaten records new history; completed fresh recommendations update the rotation.

## Running
Preserve your real backend/.env, use the new Android and backend together, sync/build in Android Studio, and restart Uvicorn. See README.md for setup.

## Validation
15 Python tests passed, including simulated OpenAI output validation. The pure Kotlin selector and DTOs compiled with a stand-in for the Compose Immutable annotation, and a standalone smoke test passed. Room migration, instrumented tests, full Android compilation, and live OpenAI requests remain unverified.
