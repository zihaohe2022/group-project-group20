import json
from math import fabs
from typing import Any

from .config import Settings
from .models import (
    MealCandidate,
    MealRanking,
    RecommendationRequest,
    RecommendationResponse,
    RecommendedMealResponse,
)


# 195B Weeks 3-4: FastAPI service coordinates GPT ranking, validation, and deterministic fallback.
class RecommendationService:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._client: Any = None
        if settings.openai_enabled and settings.openai_api_key:
            # 195B Weeks 3-4: Lazy import lets fallback mode and tests run before the OpenAI SDK is installed.
            from openai import AsyncOpenAI

            self._client = AsyncOpenAI(api_key=settings.openai_api_key)

    async def recommend(self, request: RecommendationRequest) -> RecommendationResponse:
        # 195B Week 10 recommendation revision: enforce slots before GPT sees the request.
        selections = self._select(request)
        if not request.hasUserData:
            return self._response(request, selections, "sample", "Save daily targets for nutrition-aware choices. Your meal history and tags are already used.")
        if self._client is not None:
            try:
                return await self._recommend_with_openai(request, selections)
            except Exception:
                return self._response(request, selections, "backend_fallback", "OpenAI request failed; the same three personalized slots are available locally on the backend.")
        return self._response(request, selections, "backend_fallback", "OpenAI unavailable; deterministic recommendation slots were used.")

    @classmethod
    def _select(cls, request: RecommendationRequest) -> list[tuple[MealCandidate, str]]:
        # All modes share this selection policy. No model can replace the chosen IDs.
        candidates = list({meal.id: meal for meal in cls._filter_candidates(request)}.values())
        prefs = cls._preference_scores(request)
        history = list(dict.fromkeys(request.mealHistoryIds))
        chosen: list[tuple[MealCandidate, str]] = []

        def tags(meal: MealCandidate) -> set[str]:
            return {tag.strip().lower() for tag in meal.tags if tag.strip()}

        def affinity(meal: MealCandidate) -> int:
            return sum(prefs.get(tag, 0) for tag in tags(meal))

        def nutrition(meal: MealCandidate) -> float:
            if not request.hasUserData:
                return 0.0
            return cls._score(meal, request) - sum(prefs.get(tag.lower(), 0) for tag in meal.tags) * 25.0

        def pool() -> list[MealCandidate]:
            unused = [meal for meal in candidates if meal.id not in {item.id for item, _ in chosen}]
            safe = [meal for meal in unused if not any(prefs.get(tag, 0) <= -4 for tag in tags(meal))]
            unused = safe or unused
            if request.hasUserData and request.remainingCalories is not None:
                fit = [meal for meal in unused if meal.calories <= max(request.remainingCalories, 0)]
                unused = fit or unused
            return unused

        def best(options: list[MealCandidate], key):
            # Stable ID tie-breaker (ascending) on both platforms.
            return max(sorted(options, key=lambda meal: meal.id), key=key)

        # Familiar slot uses actual eaten meal IDs and persisted least-recently-shown order.
        available = {meal.id: meal for meal in pool()}
        familiar = next((available[mid] for mid in history if mid in available), None)
        if familiar is not None:
            chosen.append((familiar, "familiar"))

        # Personalization is lexicographic: net tag affinity wins, nutrition breaks ties.
        options = pool()
        preferred = best(options, lambda meal: (affinity(meal), nutrition(meal)))
        chosen.append((preferred, "personalized" if affinity(preferred) > 0 else "nutrition"))

        # If history is missing/ineligible, fill its slot honestly with a nutrition match.
        if familiar is None:
            options = pool()
            extra = best(options, lambda meal: (nutrition(meal), affinity(meal)))
            chosen.append((extra, "nutrition"))

        # Discovery prioritizes meals not eaten before and tags without any recorded feedback.
        options = pool()
        novel = best(options, lambda meal: (meal.id not in history, len(tags(meal) - prefs.keys()), affinity(meal), nutrition(meal)))
        category = "explore" if novel.id not in history and tags(novel) - prefs.keys() else "variety"
        chosen.append((novel, category))
        return chosen

    @classmethod
    def _slot_reason(cls, meal: MealCandidate, category: str, request: RecommendationRequest) -> str:
        prefs = cls._preference_scores(request)
        tags = {tag.strip().lower() for tag in meal.tags if tag.strip()}
        net = sum(prefs.get(tag, 0) for tag in tags)
        matched = sorted((tag for tag in tags if prefs.get(tag, 0) > 0), key=lambda tag: (-prefs[tag], tag))
        unknown = sorted(tags - prefs.keys())
        if category == "familiar":
            reason = "Previously saved as eaten; rotated from your meal history."
        elif category == "personalized":
            reason = f"Matches {', '.join(matched)}; net tag affinity {net:+d}."
        elif category == "explore":
            reason = f"Not saved before; unlearned tags: {', '.join(unknown)}."
        elif category == "variety":
            reason = "Variety pick; no stronger eligible discovery option remains."
        else:
            reason = "Nutrition/availability match; no separate eligible familiar or positive-affinity pick for this slot."
        if request.hasUserData and request.remainingCalories is not None and meal.calories > max(request.remainingCalories, 0):
            reason += " Above the remaining calorie budget."
        if any(prefs.get(tag, 0) <= -4 for tag in tags):
            reason += " Contains a disliked tag; limited alternatives remain."
        return reason

    @classmethod
    def _response(cls, request, selections, source, message, explanations=None):
        return RecommendationResponse(
            recommendations=[RecommendedMealResponse(**meal.model_dump(), category=category,
                reason=cls._slot_reason(meal, category, request) + (" " + explanations[meal.id] if explanations else ""))
                for meal, category in selections], source=source, message=message)

    async def _recommend_with_openai(self, request, selections):
        # GPT explains the fixed selections; it cannot substitute breakfast or unrelated meals.
        response = await self._client.responses.parse(
            model=self._settings.openai_model,
            input=[{"role": "system", "content": "Explain exactly the three preselected FitFuel meals. Return their exact IDs, once each, with a short nutrition or flavor explanation. Do not substitute meals or invent nutrition facts, preferences, or history."},
                   {"role": "user", "content": json.dumps({"goal": request.goal, "remainingCalories": request.remainingCalories,
                    "remainingProtein": request.remainingProtein, "tagPreferences": self._preference_scores(request),
                    "selections": [{**meal.model_dump(), "category": category} for meal, category in selections]})}],
            text_format=MealRanking,
        )
        ranking = response.output_parsed
        if ranking is None or len(ranking.choices) != 3:
            raise ValueError("Missing explanations")
        explanations = {choice.mealId: choice.reason for choice in ranking.choices}
        if set(explanations) != {meal.id for meal, _ in selections}:
            raise ValueError("OpenAI changed selected meal IDs")
        return self._response(request, selections, "openai", f"Three deterministic slots with explanations from {self._settings.openai_model}.", explanations)

    # 195B Weeks 5-6: Strongly disliked tags are excluded when at least three alternatives remain; calorie fit is then enforced when possible.
    @classmethod
    def _filter_candidates(cls, request: RecommendationRequest) -> list[MealCandidate]:
        preference_scores = cls._preference_scores(request)
        strongly_disliked = {
            tag for tag, score in preference_scores.items() if score <= -4
        }

        preference_safe = [
            meal
            for meal in request.candidates
            if not any(tag.lower() in strongly_disliked for tag in meal.tags)
        ]
        candidates = preference_safe if len(preference_safe) >= 3 else list(request.candidates)

        if request.hasUserData and request.remainingCalories is not None:
            calories_left = max(request.remainingCalories, 0)
            within_budget = [meal for meal in candidates if meal.calories <= calories_left]
            if len(within_budget) >= 3:
                candidates = within_budget

        return candidates

    # 195B Weeks 5-6: Normalized preference map is reused by filtering, scoring, and explanations.
    @staticmethod
    def _preference_scores(request: RecommendationRequest) -> dict[str, int]:
        return {
            preference.tag.strip().lower(): preference.affinityScore
            for preference in request.tagPreferences
            if preference.tag.strip()
        }

    # 195B Weeks 3-4: Deterministic scoring mirrors the proof-of-concept intent without calling GPT.
    @classmethod
    def _score(cls, meal: MealCandidate, request: RecommendationRequest) -> float:
        calories_left = max(request.remainingCalories or 0, 0)
        protein_left = max(request.remainingProtein or 0, 0)
        score = 300.0 - fabs(calories_left - meal.calories)
        score += 120.0 if meal.calories <= calories_left else -100.0
        score += min(meal.protein, protein_left) * 6.0

        if request.goal == "Lose Weight":
            score -= meal.calories * 0.25
            score += meal.protein * 4.0
            if "lower-calorie" in meal.tags:
                score += 45.0
        elif request.goal == "Gain Muscle":
            score += meal.protein * 8.0
            score += meal.calories * 0.08
            if "high-protein" in meal.tags:
                score += 60.0
        else:
            score += meal.protein * 5.0

        # 195B Weeks 5-6: Tag affinity provides a bounded personalization bonus/penalty after nutrition scoring.
        preference_scores = cls._preference_scores(request)
        score += sum(preference_scores.get(tag.lower(), 0) for tag in meal.tags) * 25.0
        return score

