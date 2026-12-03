import asyncio
from types import SimpleNamespace

from app.config import Settings
from app.models import MealRanking, RecommendationRequest
from app.recommendation_service import RecommendationService


def meal(id, tags, calories=400, protein=25):
    return dict(id=id, name=id, tags=tags, calories=calories, protein=protein, emoji='-', description=id)


def request(history=('old_a', 'old_b'), **overrides):
    values = dict(date='2026-11-28', goal='Maintain', remainingCalories=650, remainingProtein=40,
                  hasUserData=True, mealHistoryIds=list(history), candidates=[
        meal('old_a', ['savory', 'chicken']), meal('old_b', ['rice', 'savory']),
        meal('salmon', ['seafood', 'rice', 'savory']), meal('pancakes', ['sweet', 'breakfast']),
        meal('steak', ['premium', 'savory']), meal('new', ['mediterranean', 'quinoa', 'vegetarian']),
        meal('other', ['savory']), meal('too_large', ['seafood', 'rice', 'savory'], 900)],
        tagPreferences=[dict(tag=t, affinityScore=s) for t,s in [('seafood',20),('rice',16),('savory',12),('sweet',-12),('premium',-8),('chicken',0)]])
    values.update(overrides)
    return RecommendationRequest(**values)


def service():
    return RecommendationService(Settings(openai_enabled=False, openai_api_key=None))


def test_three_slots_follow_weights_history_and_novelty():
    result = asyncio.run(service().recommend(request()))
    assert [(m.id,m.category) for m in result.recommendations] == [('old_a','familiar'),('salmon','personalized'),('new','explore')]
    assert '+48' in result.recommendations[1].reason
    assert 'quinoa' in result.recommendations[2].reason


def test_history_order_rotates_and_missing_history_is_honest():
    result = asyncio.run(service().recommend(request(('old_b','old_a'))))
    assert result.recommendations[0].id == 'old_b'
    result = asyncio.run(service().recommend(request(())))
    assert result.recommendations[0].id == 'salmon'
    assert 'familiar' not in [m.category for m in result.recommendations]


def test_sample_mode_uses_weights_without_openai():
    result = asyncio.run(service().recommend(request(hasUserData=False)))
    assert result.source == 'sample'
    assert result.recommendations[0].category == 'familiar'
    assert result.recommendations[1].category == 'personalized'
    assert len({m.id for m in result.recommendations}) == 3
    assert all(m.id not in ('pancakes','steak') for m in result.recommendations)


def test_zero_affinity_is_known_not_unlearned():
    r = request((), candidates=[meal('a',['known']),meal('b',['known']),meal('c',['known'])], tagPreferences=[dict(tag='known',affinityScore=0)])
    result = asyncio.run(service().recommend(r))
    assert result.recommendations[-1].category == 'variety'


def test_gpt_cannot_replace_or_reorder_slots():
    class FakeResponses:
        async def parse(self, **kwargs):
            return SimpleNamespace(output_parsed=MealRanking(choices=[dict(mealId=i,reason='Example explanation.') for i in self.ids]))
    fake = FakeResponses()
    svc = service()
    svc._client = SimpleNamespace(responses=fake)
    fake.ids = ['new','salmon','old_a']
    result = asyncio.run(svc.recommend(request()))
    assert result.source == 'openai'
    assert [m.id for m in result.recommendations] == ['old_a','salmon','new']
    fake.ids = ['pancakes','old_a','new']
    result = asyncio.run(svc.recommend(request()))
    assert result.source == 'backend_fallback'
    assert [m.id for m in result.recommendations] == ['old_a','salmon','new']
