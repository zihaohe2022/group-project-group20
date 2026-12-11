"""WHOOP integration: OAuth 2.0 sign-in, per-device token storage, and daily summaries.

WHOOP does not expose its strap's Bluetooth protocol to third parties, so FitFuel reads the
same data through WHOOP's official REST API (https://developer.whoop.com). The client secret
and every user token stay on this backend; the Android app only ever sees FitFuel's own API.

FitFuel has no user accounts, so each app install identifies itself with a random device ID
(the X-FitFuel-Device header). WHOOP tokens are stored per device ID in a local JSON file.
"""

from __future__ import annotations

import asyncio
import json
import os
import re
import secrets
import threading
import time
from collections.abc import Callable
from datetime import date, datetime, timedelta, timezone
from datetime import time as dtime
from pathlib import Path
from typing import Any
from urllib.parse import urlencode

import httpx

from .config import Settings
from .models import WhoopDailySummary

KJ_PER_KCAL = 4.184
# `offline` is required for WHOOP to issue a refresh token.
WHOOP_SCOPES = ("offline", "read:cycles", "read:recovery", "read:body_measurement")
STATE_TTL_SECONDS = 600
REFRESH_MARGIN_SECONDS = 60
DEVICE_ID_PATTERN = re.compile(r"^[A-Za-z0-9-]{16,128}$")
_OFFSET_PATTERN = re.compile(r"^([+-])(\d{2}):?(\d{2})$")


class WhoopError(Exception):
    """Base class for WHOOP integration failures; the message is safe to show to the user."""


class WhoopNotConfigured(WhoopError):
    pass


class WhoopNotConnected(WhoopError):
    pass


class WhoopAuthorizationError(WhoopError):
    pass


class WhoopUpstreamError(WhoopError):
    pass


def is_valid_device_id(value: str | None) -> bool:
    return bool(value and DEVICE_ID_PATTERN.fullmatch(value))


def parse_whoop_time(value: str) -> datetime:
    parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    return parsed if parsed.tzinfo else parsed.replace(tzinfo=timezone.utc)


def parse_timezone_offset(value: str | None) -> timezone:
    if not value or value == "Z":
        return timezone.utc
    match = _OFFSET_PATTERN.fullmatch(value)
    if match is None:
        raise ValueError(f"Unrecognized timezone offset: {value!r}")
    sign = 1 if match.group(1) == "+" else -1
    return timezone(sign * timedelta(hours=int(match.group(2)), minutes=int(match.group(3))))


def format_whoop_time(value: datetime) -> str:
    return value.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


def pick_cycle_for_day(cycles: list[dict[str, Any]], day: date, now: datetime) -> dict[str, Any] | None:
    """Choose the WHOOP cycle that represents a calendar day.

    A WHOOP cycle runs from falling asleep to falling asleep, so the "Dec 11" cycle usually
    starts on the night of Dec 10. The cycle that contains local noon of the day wins; failing
    that, the cycle with the most overlap with the day is used.
    """
    best: dict[str, Any] | None = None
    best_overlap = timedelta(0)
    for cycle in cycles:
        try:
            tz = parse_timezone_offset(cycle.get("timezone_offset"))
            start = parse_whoop_time(cycle["start"])
            end = parse_whoop_time(cycle["end"]) if cycle.get("end") else None
        except (KeyError, TypeError, ValueError):
            continue

        day_start = datetime.combine(day, dtime.min, tzinfo=tz)
        # The current (open) cycle must not stand in for a day that has not started yet.
        if end is None and day_start > now:
            continue
        noon = day_start + timedelta(hours=12)
        if start <= noon and (end is None or noon < end):
            return cycle

        overlap = min(end or now, day_start + timedelta(days=1)) - max(start, day_start)
        if overlap > best_overlap:
            best, best_overlap = cycle, overlap
    return best


class WhoopTokenStore:
    """Small JSON file keyed by device ID. Written atomically with owner-only permissions."""

    def __init__(self, path: Path) -> None:
        self._path = path
        self._lock = threading.Lock()

    def _read(self) -> dict[str, dict[str, Any]]:
        try:
            data = json.loads(self._path.read_text(encoding="utf-8"))
        except FileNotFoundError:
            return {}
        except (OSError, json.JSONDecodeError):
            return {}
        return data if isinstance(data, dict) else {}

    def _write(self, data: dict[str, dict[str, Any]]) -> None:
        self._path.parent.mkdir(parents=True, exist_ok=True)
        temp_path = self._path.with_name(self._path.name + ".tmp")
        fd = os.open(temp_path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            json.dump(data, handle)
        os.replace(temp_path, self._path)

    def get(self, device_id: str) -> dict[str, Any] | None:
        with self._lock:
            return self._read().get(device_id)

    def save(self, device_id: str, record: dict[str, Any]) -> None:
        with self._lock:
            data = self._read()
            data[device_id] = record
            self._write(data)

    def delete(self, device_id: str) -> bool:
        with self._lock:
            data = self._read()
            if data.pop(device_id, None) is None:
                return False
            self._write(data)
            return True


class WhoopService:
    def __init__(
        self,
        settings: Settings,
        transport: httpx.AsyncBaseTransport | None = None,
        clock: Callable[[], float] = time.time,
    ) -> None:
        self._settings = settings
        self._transport = transport
        self._clock = clock
        self._store = WhoopTokenStore(Path(settings.whoop_token_file))
        self._pending: dict[str, tuple[str, float]] = {}
        self._pending_lock = threading.Lock()
        # WHOOP rotates refresh tokens, so two concurrent refreshes for one device would race.
        self._refresh_locks: dict[str, asyncio.Lock] = {}

    @property
    def configured(self) -> bool:
        return bool(self._settings.whoop_client_id and self._settings.whoop_client_secret)

    def is_connected(self, device_id: str) -> bool:
        return self._store.get(device_id) is not None

    # ---- OAuth sign-in -------------------------------------------------------------------

    def authorization_url(self, device_id: str) -> str:
        self._require_configured()
        state = secrets.token_urlsafe(24)
        now = self._clock()
        with self._pending_lock:
            self._pending = {key: value for key, value in self._pending.items() if value[1] > now}
            self._pending[state] = (device_id, now + STATE_TTL_SECONDS)
        query = urlencode(
            {
                "response_type": "code",
                "client_id": self._settings.whoop_client_id,
                "redirect_uri": self._settings.whoop_redirect_uri,
                "scope": " ".join(WHOOP_SCOPES),
                "state": state,
            }
        )
        return f"{self._settings.whoop_oauth_base}/auth?{query}"

    async def complete_authorization(self, code: str, state: str) -> str:
        self._require_configured()
        with self._pending_lock:
            entry = self._pending.pop(state, None)
        if entry is None or entry[1] <= self._clock():
            raise WhoopAuthorizationError(
                "This WHOOP sign-in link expired or was already used. Start again from FitFuel."
            )
        device_id = entry[0]
        payload = await self._token_request(
            {
                "grant_type": "authorization_code",
                "code": code,
                "redirect_uri": self._settings.whoop_redirect_uri,
            }
        )
        self._store.save(device_id, self._token_record(payload))
        return device_id

    async def disconnect(self, device_id: str) -> None:
        if self._store.get(device_id) is None:
            return
        try:
            token = await self._access_token(device_id)
            async with self._client() as client:
                await client.delete(
                    f"{self._settings.whoop_api_base}/v2/user/access",
                    headers={"Authorization": f"Bearer {token}"},
                )
        except (WhoopError, httpx.HTTPError):
            # Revoking at WHOOP is best effort; the local tokens are removed either way.
            pass
        finally:
            self._store.delete(device_id)

    # ---- Data ----------------------------------------------------------------------------

    async def daily_summary(self, device_id: str, day: date) -> WhoopDailySummary:
        self._require_configured()
        if self._store.get(device_id) is None:
            raise WhoopNotConnected("WHOOP is not connected for this device.")

        now = self._now()
        if day > now.date() + timedelta(days=1):
            return WhoopDailySummary(date=day.isoformat(), message="That day has not happened yet.")

        window_start = datetime.combine(day - timedelta(days=1), dtime.min, tzinfo=timezone.utc)
        window_end = min(datetime.combine(day + timedelta(days=2), dtime.min, tzinfo=timezone.utc), now)
        page = await self._api_get(
            device_id,
            "/v2/cycle",
            {"start": format_whoop_time(window_start), "end": format_whoop_time(window_end), "limit": 25},
        )
        cycles = page.get("records", []) if page else []
        cycle = pick_cycle_for_day(cycles, day, now)
        body = await self._optional_get(device_id, "/v2/user/measurement/body")

        summary = WhoopDailySummary(date=day.isoformat())
        if body:
            weight = body.get("weight_kilogram")
            height = body.get("height_meter")
            summary.weightKg = round(float(weight), 1) if weight else None
            summary.heightCm = round(float(height) * 100) if height else None

        if cycle is None:
            summary.message = f"WHOOP has no data for {day.isoformat()} yet."
            return summary

        start = parse_whoop_time(cycle["start"])
        end = parse_whoop_time(cycle["end"]) if cycle.get("end") else None
        summary.cycleId = cycle.get("id")
        summary.scoreState = cycle.get("score_state")
        summary.cycleInProgress = end is None
        summary.cycleHours = round(max(((end or now) - start).total_seconds(), 0) / 3600, 2)

        score = cycle.get("score") or {}
        kilojoule = score.get("kilojoule")
        if kilojoule is not None:
            summary.totalCalories = round(float(kilojoule) / KJ_PER_KCAL)
        if score.get("strain") is not None:
            summary.strain = round(float(score["strain"]), 1)
        if score.get("average_heart_rate") is not None:
            summary.averageHeartRate = int(score["average_heart_rate"])

        if summary.cycleId is not None:
            recovery = await self._optional_get(device_id, f"/v2/cycle/{summary.cycleId}/recovery")
            recovery_score = (recovery or {}).get("score") or {}
            if recovery_score.get("recovery_score") is not None:
                summary.recoveryScore = round(float(recovery_score["recovery_score"]))
            if recovery_score.get("resting_heart_rate") is not None:
                summary.restingHeartRate = round(float(recovery_score["resting_heart_rate"]))

        if summary.totalCalories is None:
            state = (summary.scoreState or "not scored").replace("_", " ").lower()
            summary.message = f"WHOOP hasn't scored this day yet ({state})."
        elif summary.cycleInProgress:
            summary.message = "This WHOOP day is still in progress; calories are so far today."
        return summary

    # ---- HTTP helpers ----------------------------------------------------------------------

    def _client(self) -> httpx.AsyncClient:
        return httpx.AsyncClient(transport=self._transport, timeout=httpx.Timeout(15.0))

    def _now(self) -> datetime:
        return datetime.fromtimestamp(self._clock(), tz=timezone.utc)

    def _require_configured(self) -> None:
        if not self.configured:
            raise WhoopNotConfigured(
                "WHOOP is not set up on the backend. Add WHOOP_CLIENT_ID and WHOOP_CLIENT_SECRET to backend/.env."
            )

    def _token_record(self, payload: dict[str, Any], previous_refresh_token: str | None = None) -> dict[str, Any]:
        access_token = payload.get("access_token")
        if not access_token:
            raise WhoopUpstreamError("WHOOP did not return an access token.")
        expires_in = int(payload.get("expires_in") or 3600)
        return {
            "access_token": access_token,
            "refresh_token": payload.get("refresh_token") or previous_refresh_token,
            "expires_at": self._clock() + expires_in,
        }

    async def _token_request(self, form: dict[str, str]) -> dict[str, Any]:
        data = {
            **form,
            "client_id": self._settings.whoop_client_id or "",
            "client_secret": self._settings.whoop_client_secret or "",
        }
        try:
            async with self._client() as client:
                response = await client.post(f"{self._settings.whoop_oauth_base}/token", data=data)
        except httpx.HTTPError as error:
            raise WhoopUpstreamError("Could not reach WHOOP. Check the backend's internet connection.") from error
        if response.status_code in (400, 401):
            raise WhoopAuthorizationError("WHOOP rejected the sign-in. Connect WHOOP again.")
        if response.status_code >= 300:
            raise WhoopUpstreamError(f"WHOOP sign-in failed (HTTP {response.status_code}).")
        return response.json()

    def _refresh_lock(self, device_id: str) -> asyncio.Lock:
        lock = self._refresh_locks.get(device_id)
        if lock is None:
            lock = self._refresh_locks.setdefault(device_id, asyncio.Lock())
        return lock

    async def _access_token(self, device_id: str, rejected_token: str | None = None) -> str:
        def usable(record: dict[str, Any]) -> bool:
            return (
                record.get("access_token") != rejected_token
                and float(record.get("expires_at", 0)) - REFRESH_MARGIN_SECONDS > self._clock()
            )

        record = self._store.get(device_id)
        if record is None:
            raise WhoopNotConnected("WHOOP is not connected for this device.")
        if usable(record):
            return record["access_token"]

        async with self._refresh_lock(device_id):
            # Another request may have refreshed while this one waited for the lock.
            record = self._store.get(device_id)
            if record is None:
                raise WhoopNotConnected("WHOOP is not connected for this device.")
            if usable(record):
                return record["access_token"]
            refresh_token = record.get("refresh_token")
            if not refresh_token:
                self._store.delete(device_id)
                raise WhoopNotConnected("The WHOOP session expired. Connect WHOOP again.")
            try:
                payload = await self._token_request(
                    {"grant_type": "refresh_token", "refresh_token": refresh_token, "scope": "offline"}
                )
            except WhoopAuthorizationError as error:
                self._store.delete(device_id)
                raise WhoopNotConnected("The WHOOP session expired. Connect WHOOP again.") from error
            new_record = self._token_record(payload, previous_refresh_token=refresh_token)
            self._store.save(device_id, new_record)
            return new_record["access_token"]

    async def _send_get(self, path: str, token: str, params: dict[str, Any] | None) -> httpx.Response:
        try:
            async with self._client() as client:
                return await client.get(
                    f"{self._settings.whoop_api_base}{path}",
                    params=params,
                    headers={"Authorization": f"Bearer {token}"},
                )
        except httpx.HTTPError as error:
            raise WhoopUpstreamError("Could not reach WHOOP. Check the backend's internet connection.") from error

    async def _api_get(self, device_id: str, path: str, params: dict[str, Any] | None = None) -> dict[str, Any] | None:
        token = await self._access_token(device_id)
        response = await self._send_get(path, token, params)
        if response.status_code == 401:
            token = await self._access_token(device_id, rejected_token=token)
            response = await self._send_get(path, token, params)
            if response.status_code == 401:
                self._store.delete(device_id)
                raise WhoopNotConnected("WHOOP no longer accepts this connection. Connect WHOOP again.")
        if response.status_code == 404:
            return None
        if response.status_code == 429:
            raise WhoopUpstreamError("WHOOP's rate limit was reached. Try again in a minute.")
        if response.status_code >= 300:
            raise WhoopUpstreamError(f"WHOOP request failed (HTTP {response.status_code}).")
        return response.json()

    async def _optional_get(self, device_id: str, path: str) -> dict[str, Any] | None:
        """Fetch data that is nice to have (body, recovery) without failing the whole sync."""
        try:
            return await self._api_get(device_id, path)
        except WhoopUpstreamError:
            return None
