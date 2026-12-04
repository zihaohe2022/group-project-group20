from locust import HttpUser, between, task


CANDIDATES = [
    {
        "id": "caesar_salad",
        "name": "Caesar Salad",
        "calories": 350,
        "protein": 12,
        "tags": ["italian", "salad", "savory", "light", "lower-calorie"],
        "emoji": "salad",
        "description": "A lighter option.",
    },
    {
        "id": "carbonara",
        "name": "Spaghetti Carbonara",
        "calories": 500,
        "protein": 18,
        "tags": ["italian", "pasta", "savory", "comfort", "higher-calorie"],
        "emoji": "pasta",
        "description": "A richer pasta option.",
    },
    {
        "id": "filet_mignon",
        "name": "Filet Mignon",
        "calories": 550,
        "protein": 40,
        "tags": ["beef", "steak", "savory", "high-protein", "premium"],
        "emoji": "steak",
        "description": "A protein-forward option.",
    },
]


class FitFuelUser(HttpUser):
    wait_time = between(0.2, 1.0)

    @task(1)
    def health(self):
        self.client.get("/health")

    @task(4)
    def recommendations(self):
        self.client.post(
            "/api/v1/recommendations",
            json={
                "date": "2026-12-03",
                "goal": "Gain Muscle",
                "remainingCalories": 650,
                "remainingProtein": 45,
                "hasUserData": True,
                "candidates": CANDIDATES,
            },
        )
