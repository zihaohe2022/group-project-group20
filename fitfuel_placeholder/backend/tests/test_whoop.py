"""WHOOP integration tests. A fake WHOOP server (httpx.MockTransport) stands in for the real API,
so no WHOOP account, network access or credentials are needed."""

import json
import os
import stat
from datetime import date, datetime, timezone
from urllib.parse import parse_qs, urlparse

import httpx
import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import app
from app.whoop import WhoopService, pick_cycle_for_day
from app.whoop_routes import get_whoop_service

DEVICE = "test-device-0123456789abcdef"
HEADERS = {"X-FitFuel-Device": DEVICE}
# 2026-12-11 20:00 UTC is noon in Pacific time (-08:00), partway through the Dec 11 WHOOP cycle.
NOW = datetime(2026, 12, 11, 20, 0, tzinfo=timezone.utc).timestamp()

CURRENT_CYCLE = {
    "id": 1003,
    "start": "2026-12-11T07:30:00.000Z",
    "timezone_offset": "-08:00",
    "score_state": "SCORED",
    "score": {"strain": 8.1, "kilojoule": 5000.0, "average_heart_rate": 71, "max_heart_rate": 140},
}
DEC_10_CYCLE = {
    "id": 1002,
    "start": "2026-12-10T07:00:00.000Z",
    "end": "2026-12-11T07:30:00.000Z",
    "timezone_offset": "-08:00",
    "score_state": "SCORED",
    "score": {"strain": 12.345, "kilojoule": 10460.0, "average_heart_rate": 68, "max_heart_rate": 160},
}
DEC_09_CYCLE = {
    "id": 1001,
    "start": "2026-12-09T06:45:00.000Z",
    "end": "2026-12-10T07:00:00.000Z",
    "timezone_offset": "-08:00",
    "score_state": "SCORED",
    "score": {"strain": 10.0, "kilojoule": 9000.0, "average_heart_rate": 65, "max_heart_rate": 150},
}


class FakeWhoop:
    def __init__(self) -> None:
        self.requests: list[httpx.Request] = []
        self.token_responses: list[httpx.Response] = []
        self.cycles = [CURRENT_CYCLE, DEC_10_CYCLE, DEC_09_CYCLE]
        self.rejected_access_tokens: set[str] = set()
        self.clock = {"now": NOW}
        self.service: WhoopService | None = None

    def queue_tokens(self, access: str, refresh: str, expires_in: int = 3600) -> None:
        self.token_responses.append(
            httpx.Response(
                200,
                json={
                    "access_token": access,
                    "refresh_token": refresh,
                    "expires_in": expires_in,
                    "scope": "offline read:cycles read:recovery read:body_measurement",
                    "token_type": "bearer",
                },
            )
        )

    def token_requests(self) -> list[dict[str, list[str]]]:
        return [
            parse_qs(request.content.decode())
            for request in self.requests
            if request.url.path.endswith("/oauth/oauth2/token")
        ]

    def handler(self, request: httpx.Request) -> httpx.Response:
        self.requests.append(request)
        path = request.url.path
        if path.endswith("/oauth/oauth2/token"):
            if not self.token_responses:
                return httpx.Response(400, json={"error": "invalid_grant"})
            return self.token_responses.pop(0)

        token = request.headers.get("Authorization", "").removeprefix("Bearer ")
        if not token or token in self.rejected_access_tokens:
            return httpx.Response(401)
        if request.method == "DELETE" and path.endswith("/v2/user/access"):
            return httpx.Response(204)
        if path.endswith("/v2/cycle"):
            return httpx.Response(200, json={"records": self.cycles, "next_token": None})
        if path.endswith("/v2/cycle/1002/recovery"):
            return httpx.Response(
                200,
                json={
                    "cycle_id": 1002,
                    "score_state": "SCORED",
                    "score": {"recovery_score": 64.0, "resting_heart_rate": 52.0, "hrv_rmssd_milli": 45.2},
                },
            )
        if path.endswith("/v2/user/measurement/body"):
            return httpx.Response(200, json={"height_meter": 1.8, "weight_kilogram": 81.647, "max_heart_rate": 190})
        return httpx.Response(404)


def make_service(fake: FakeWhoop, tmp_path, configured: bool = True) -> WhoopService:
    settings = Settings(
        openai_enabled=False,
        openai_api_key=None,
        whoop_client_id="client-id" if configured else None,
        whoop_client_secret="client-secret" if configured else None,
        whoop_redirect_uri="http://localhost:8000/auth/whoop/callback",
        whoop_token_file=str(tmp_path / "whoop_tokens.json"),
    )
    return WhoopService(settings, transport=httpx.MockTransport(fake.handler), clock=lambda: fake.clock["now"])


@pytest.fixture
def fake(tmp_path):
    whoop = FakeWhoop()
    whoop.service = make_service(whoop, tmp_path)
    app.dependency_overrides[get_whoop_service] = lambda: whoop.service
    yield whoop
    app.dependency_overrides.pop(get_whoop_service, None)


@pytest.fixture
def client():
    return TestClient(app)


def start_login(client: TestClient) -> dict[str, list[str]]:
    response = client.get("/auth/whoop/login", params={"device_id": DEVICE}, follow_redirects=False)
    assert response.status_code == 302
    return parse_qs(urlparse(response.headers["location"]).query)


def connect(client: TestClient, fake: FakeWhoop) -> None:
    state = start_login(client)["state"][0]
    fake.queue_tokens("access-1", "refresh-1")
    response = client.get("/auth/whoop/callback", params={"code": "auth-code", "state": state})
    assert response.status_code == 200
    assert "WHOOP connected" in response.text


def test_login_redirects_to_whoop_with_offline_scope(client, fake) -> None:
    response = client.get("/auth/whoop/login", params={"device_id": DEVICE}, follow_redirects=False)
    assert response.status_code == 302
    location = urlparse(response.headers["location"])
    assert location.netloc == "api.prod.whoop.com"
    assert location.path == "/oauth/oauth2/auth"
    query = parse_qs(location.query)
    assert query["response_type"] == ["code"]
    assert query["client_id"] == ["client-id"]
    assert query["redirect_uri"] == ["http://localhost:8000/auth/whoop/callback"]
    scopes = query["scope"][0].split()
    assert {"offline", "read:cycles", "read:recovery", "read:body_measurement"} <= set(scopes)
    assert len(query["state"][0]) >= 20
    assert "client-secret" not in response.headers["location"]


def test_callback_exchanges_code_and_stores_tokens_privately(client, fake, tmp_path) -> None:
    connect(client, fake)

    [token_request] = fake.token_requests()
    assert token_request["grant_type"] == ["authorization_code"]
    assert token_request["code"] == ["auth-code"]
    assert token_request["client_secret"] == ["client-secret"]
    assert token_request["redirect_uri"] == ["http://localhost:8000/auth/whoop/callback"]

    status = client.get("/api/v1/whoop/status", headers=HEADERS)
    assert status.json() == {"configured": True, "connected": True}

    token_file = tmp_path / "whoop_tokens.json"
    stored = json.loads(token_file.read_text())
    assert stored[DEVICE]["refresh_token"] == "refresh-1"
    if os.name == "posix":
        assert stat.S_IMODE(token_file.stat().st_mode) == 0o600


def test_callback_rejects_unknown_state(client, fake) -> None:
    unknown = client.get("/auth/whoop/callback", params={"code": "auth-code", "state": "not-a-real-state"})
    assert unknown.status_code == 400
    assert fake.token_requests() == []
    assert client.get("/api/v1/whoop/status", headers=HEADERS).json()["connected"] is False


def test_state_is_single_use(client, fake) -> None:
    state = start_login(client)["state"][0]
    fake.queue_tokens("access-1", "refresh-1")
    assert client.get("/auth/whoop/callback", params={"code": "c", "state": state}).status_code == 200
    replay = client.get("/auth/whoop/callback", params={"code": "c", "state": state})
    assert replay.status_code == 400
    assert len(fake.token_requests()) == 1


def test_expired_state_is_rejected(client, fake) -> None:
    state = start_login(client)["state"][0]
    fake.clock["now"] += 601
    response = client.get("/auth/whoop/callback", params={"code": "c", "state": state})
    assert response.status_code == 400
    assert fake.token_requests() == []


def test_callback_shows_whoop_error(client, fake) -> None:
    response = client.get(
        "/auth/whoop/callback",
        params={"error": "access_denied", "error_description": "<script>alert(1)</script>"},
    )
    assert response.status_code == 400
    assert "<script>" not in response.text
    assert "&lt;script&gt;" in response.text


def test_daily_summary_maps_cycle_recovery_and_body(client, fake) -> None:
    connect(client, fake)
    response = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
    assert response.status_code == 200
    payload = response.json()
    assert payload == {
        "date": "2026-12-10",
        "cycleId": 1002,
        "scoreState": "SCORED",
        "cycleInProgress": False,
        "cycleHours": 24.5,
        "totalCalories": 2500,  # 10460 kJ / 4.184
        "strain": 12.3,
        "averageHeartRate": 68,
        "recoveryScore": 64,
        "restingHeartRate": 52,
        "weightKg": 81.6,
        "heightCm": 180,
        "message": None,
    }

    cycle_request = next(r for r in fake.requests if r.url.path.endswith("/v2/cycle"))
    assert cycle_request.headers["Authorization"] == "Bearer access-1"
    assert cycle_request.url.params["start"] == "2026-12-09T00:00:00.000Z"
    assert cycle_request.url.params["end"] == "2026-12-11T20:00:00.000Z"


def test_daily_summary_for_today_uses_cycle_in_progress(client, fake) -> None:
    connect(client, fake)
    payload = client.get("/api/v1/whoop/daily", params={"date": "2026-12-11"}, headers=HEADERS).json()
    assert payload["cycleId"] == 1003
    assert payload["cycleInProgress"] is True
    assert payload["cycleHours"] == 12.5
    assert payload["totalCalories"] == 1195
    assert payload["recoveryScore"] is None
    assert "in progress" in payload["message"]


def test_daily_summary_for_future_day_has_no_cycle(client, fake) -> None:
    connect(client, fake)
    payload = client.get("/api/v1/whoop/daily", params={"date": "2026-12-12"}, headers=HEADERS).json()
    assert payload["cycleId"] is None
    assert payload["totalCalories"] is None
    assert payload["weightKg"] == 81.6
    assert "no data" in payload["message"]


def test_unscored_cycle_reports_pending(client, fake) -> None:
    fake.cycles = [dict(DEC_10_CYCLE, score_state="PENDING_SCORE", score=None)]
    connect(client, fake)
    payload = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS).json()
    assert payload["totalCalories"] is None
    assert payload["message"] == "WHOOP hasn't scored this day yet (pending score)."


def test_expired_access_token_is_refreshed_and_rotated(client, fake, tmp_path) -> None:
    connect(client, fake)
    fake.clock["now"] += 3600
    fake.queue_tokens("access-2", "refresh-2")

    response = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
    assert response.status_code == 200

    refresh_request = fake.token_requests()[-1]
    assert refresh_request["grant_type"] == ["refresh_token"]
    assert refresh_request["refresh_token"] == ["refresh-1"]
    assert refresh_request["scope"] == ["offline"]
    stored = json.loads((tmp_path / "whoop_tokens.json").read_text())
    assert stored[DEVICE]["access_token"] == "access-2"
    assert stored[DEVICE]["refresh_token"] == "refresh-2"


def test_api_401_triggers_one_refresh_and_retry(client, fake) -> None:
    connect(client, fake)
    fake.rejected_access_tokens.add("access-1")
    fake.queue_tokens("access-2", "refresh-2")

    response = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
    assert response.status_code == 200
    assert response.json()["totalCalories"] == 2500
    assert len(fake.token_requests()) == 2


def test_rejected_refresh_disconnects_device(client, fake) -> None:
    connect(client, fake)
    fake.clock["now"] += 3600  # access token expired; no refresh response queued -> WHOOP answers 400

    response = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
    assert response.status_code == 401
    assert "Connect WHOOP again" in response.json()["detail"]
    assert client.get("/api/v1/whoop/status", headers=HEADERS).json()["connected"] is False


def test_daily_requires_connection(client, fake) -> None:
    response = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
    assert response.status_code == 401


def test_rate_limit_is_reported_as_upstream_error(client, fake) -> None:
    connect(client, fake)
    original = fake.handler

    def rate_limited(request: httpx.Request) -> httpx.Response:
        if request.url.path.endswith("/v2/cycle"):
            fake.requests.append(request)
            return httpx.Response(429)
        return original(request)

    fake.service._transport = httpx.MockTransport(rate_limited)
    response = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
    assert response.status_code == 502
    assert "rate limit" in response.json()["detail"]


def test_device_header_is_validated(client, fake) -> None:
    assert client.get("/api/v1/whoop/status", headers={"X-FitFuel-Device": "short"}).status_code == 400
    assert client.get("/api/v1/whoop/status").status_code == 422
    login = client.get("/auth/whoop/login", params={"device_id": "../../etc"}, follow_redirects=False)
    assert login.status_code == 400


def test_disconnect_revokes_and_forgets_tokens(client, fake) -> None:
    connect(client, fake)
    response = client.post("/api/v1/whoop/disconnect", headers=HEADERS)
    assert response.json() == {"configured": True, "connected": False}

    revoke = next(r for r in fake.requests if r.method == "DELETE")
    assert revoke.url.path.endswith("/v2/user/access")
    assert revoke.headers["Authorization"] == "Bearer access-1"
    assert client.get("/api/v1/whoop/status", headers=HEADERS).json()["connected"] is False


def test_unconfigured_backend_explains_setup(client, tmp_path) -> None:
    fake = FakeWhoop()
    app.dependency_overrides[get_whoop_service] = lambda: make_service(fake, tmp_path, configured=False)
    try:
        login = client.get("/auth/whoop/login", params={"device_id": DEVICE}, follow_redirects=False)
        assert login.status_code == 503
        assert "WHOOP_CLIENT_ID" in login.text
        assert client.get("/api/v1/whoop/status", headers=HEADERS).json() == {"configured": False, "connected": False}
        daily = client.get("/api/v1/whoop/daily", params={"date": "2026-12-10"}, headers=HEADERS)
        assert daily.status_code == 503
    finally:
        app.dependency_overrides.pop(get_whoop_service, None)
    assert fake.requests == []


def test_pick_cycle_prefers_cycle_containing_local_noon() -> None:
    now = datetime.fromtimestamp(NOW, tz=timezone.utc)
    cycles = [CURRENT_CYCLE, DEC_10_CYCLE, DEC_09_CYCLE]
    assert pick_cycle_for_day(cycles, date(2026, 12, 10), now)["id"] == 1002
    assert pick_cycle_for_day(cycles, date(2026, 12, 9), now)["id"] == 1001
    assert pick_cycle_for_day(cycles, date(2026, 12, 11), now)["id"] == 1003
    assert pick_cycle_for_day(cycles, date(2026, 12, 12), now) is None
    assert pick_cycle_for_day([], date(2026, 12, 10), now) is None
