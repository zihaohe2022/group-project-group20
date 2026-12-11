from pydantic import BaseModel, Field, model_validator


# 195B Weeks 3-4: Android supplies its catalog so nutrition values remain controlled by FitFuel, not GPT.
class MealCandidate(BaseModel):
    id: str
    name: str
    calories: int = Field(ge=0)
    protein: int = Field(ge=0)
    tags: list[str]
    emoji: str
    description: str


# 195B Weeks 5-6: Backend receives the Android-persisted tag score instead of maintaining duplicate preference state.
class TagPreferenceContext(BaseModel):
    tag: str
    affinityScore: int = Field(ge=-20, le=20)
    positiveSignals: int = Field(default=0, ge=0)
    negativeSignals: int = Field(default=0, ge=0)


# 195B Weeks 3-4: Request context mirrors the selected Room-backed day in the Android app.
class RecommendationRequest(BaseModel):
    date: str
    goal: str | None = None
    remainingCalories: int | None = None
    remainingProtein: int | None = None
    hasUserData: bool = False
    candidates: list[MealCandidate]
    # 195B Weeks 5-6: Preference context is optional for backward compatibility with older Android builds.
    tagPreferences: list[TagPreferenceContext] = Field(default_factory=list)

    # 195B Week 10 recommendation revision: IDs ordered least recently recommended first.
    mealHistoryIds: list[str] = Field(default_factory=list)

    @model_validator(mode="after")
    def require_three_candidates(self) -> "RecommendationRequest":
        if len({meal.id for meal in self.candidates}) < 3:
            raise ValueError("At least three candidate meals are required.")
        if len({meal.id for meal in self.candidates}) != len(self.candidates):
            raise ValueError("Candidate meal IDs must be unique.")
        return self


# 195B Weeks 3-4: Structured Output schema restricts GPT to meal IDs and explanations only.
class RankedMealChoice(BaseModel):
    mealId: str
    reason: str


# 195B Weeks 3-4: GPT must return exactly three ranked choices.
class MealRanking(BaseModel):
    choices: list[RankedMealChoice] = Field(min_length=3, max_length=3)


# 195B Weeks 3-4: Response includes catalog-controlled nutrition values plus the GPT explanation.
class RecommendedMealResponse(MealCandidate):
    reason: str
    category: str = "nutrition"


# 195B Weeks 3-4: Source and message fields expose fallback behavior to the Android UI.
class RecommendationResponse(BaseModel):
    recommendations: list[RecommendedMealResponse]
    source: str
    message: str | None = None


# 195B Weeks 3-4: Health response reports whether the server is configured to call OpenAI.
class HealthResponse(BaseModel):
    status: str
    openaiConfigured: bool
    model: str
    # Hardware integration: true when WHOOP client credentials are present in backend/.env.
    whoopConfigured: bool = False


# Hardware integration: connection state for one FitFuel install (identified by X-FitFuel-Device).
class WhoopStatusResponse(BaseModel):
    configured: bool
    connected: bool


# Hardware integration: one WHOOP day (physiological cycle) mapped to FitFuel's units.
# totalCalories is WHOOP's energy expenditure for the cycle (kilojoule / 4.184). The Android app
# subtracts its own resting (BMR) estimate for cycleHours before filling "Calories Burned".
class WhoopDailySummary(BaseModel):
    date: str
    cycleId: int | None = None
    scoreState: str | None = None
    cycleInProgress: bool = False
    cycleHours: float | None = None
    totalCalories: int | None = None
    strain: float | None = None
    averageHeartRate: int | None = None
    recoveryScore: int | None = None
    restingHeartRate: int | None = None
    weightKg: float | None = None
    heightCm: int | None = None
    message: str | None = None
