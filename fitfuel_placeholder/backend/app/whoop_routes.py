from datetime import date
from functools import lru_cache
from html import escape

from fastapi import APIRouter, Depends, Header, HTTPException, Query
from fastapi.responses import HTMLResponse, RedirectResponse

from .config import Settings, get_settings
from .models import WhoopDailySummary, WhoopStatusResponse
from .whoop import (
    WhoopAuthorizationError,
    WhoopError,
    WhoopNotConfigured,
    WhoopNotConnected,
    WhoopService,
    is_valid_device_id,
)

# Hardware integration: WHOOP sign-in (browser) and data (Android) endpoints.
router = APIRouter()


@lru_cache(maxsize=4)
def _cached_whoop_service(
    client_id: str | None,
    client_secret: str | None,
    redirect_uri: str,
    token_file: str,
    api_base: str,
    oauth_base: str,
) -> WhoopService:
    # One instance per configuration so pending sign-in states survive between requests.
    return WhoopService(
        Settings(
            whoop_client_id=client_id,
            whoop_client_secret=client_secret,
            whoop_redirect_uri=redirect_uri,
            whoop_token_file=token_file,
            whoop_api_base=api_base,
            whoop_oauth_base=oauth_base,
        )
    )


def get_whoop_service(settings: Settings = Depends(get_settings)) -> WhoopService:
    return _cached_whoop_service(
        settings.whoop_client_id,
        settings.whoop_client_secret,
        settings.whoop_redirect_uri,
        settings.whoop_token_file,
        settings.whoop_api_base,
        settings.whoop_oauth_base,
    )


def device_id_header(x_fitfuel_device: str = Header(...)) -> str:
    if not is_valid_device_id(x_fitfuel_device):
        raise HTTPException(status_code=400, detail="Invalid X-FitFuel-Device header.")
    return x_fitfuel_device


def _http_error(error: WhoopError) -> HTTPException:
    if isinstance(error, WhoopNotConnected):
        return HTTPException(status_code=401, detail=str(error))
    if isinstance(error, WhoopNotConfigured):
        return HTTPException(status_code=503, detail=str(error))
    return HTTPException(status_code=502, detail=str(error))


def _page(title: str, body: str, status_code: int = 200) -> HTMLResponse:
    html = f"""<!DOCTYPE html>
<html lang="en">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>FitFuel · {escape(title)}</title>
<style>body{{font-family:system-ui,sans-serif;max-width:32rem;margin:3rem auto;padding:0 1.25rem;line-height:1.5;color:#1c1b1f}}
h1{{font-size:1.4rem;color:#b71c1c}}</style></head>
<body><h1>{escape(title)}</h1><p>{escape(body)}</p></body></html>"""
    return HTMLResponse(html, status_code=status_code)


@router.get("/auth/whoop/login", include_in_schema=False)
async def whoop_login(
    device_id: str = Query(...),
    service: WhoopService = Depends(get_whoop_service),
):
    if not is_valid_device_id(device_id):
        return _page("Can't connect WHOOP", "This link is missing a valid FitFuel device ID. Start again from the app.", 400)
    try:
        return RedirectResponse(service.authorization_url(device_id), status_code=302)
    except WhoopNotConfigured as error:
        return _page("WHOOP isn't set up", str(error), 503)


@router.get("/auth/whoop/callback", include_in_schema=False)
async def whoop_callback(
    code: str | None = None,
    state: str | None = None,
    error: str | None = None,
    error_description: str | None = None,
    service: WhoopService = Depends(get_whoop_service),
) -> HTMLResponse:
    if error:
        reason = error_description or error
        return _page("WHOOP wasn't connected", f"WHOOP said: {reason}. You can close this tab and try again from FitFuel.", 400)
    if not code or not state:
        return _page("WHOOP wasn't connected", "The sign-in response was incomplete. Start again from FitFuel.", 400)
    try:
        await service.complete_authorization(code, state)
    except WhoopAuthorizationError as auth_error:
        return _page("WHOOP wasn't connected", str(auth_error), 400)
    except WhoopError as other_error:
        return _page("WHOOP wasn't connected", str(other_error), 502)
    return _page("WHOOP connected", "You can close this tab and go back to FitFuel, then tap \"Sync from WHOOP\".")


@router.get("/api/v1/whoop/status", response_model=WhoopStatusResponse)
async def whoop_status(
    device_id: str = Depends(device_id_header),
    service: WhoopService = Depends(get_whoop_service),
) -> WhoopStatusResponse:
    return WhoopStatusResponse(configured=service.configured, connected=service.is_connected(device_id))


@router.get("/api/v1/whoop/daily", response_model=WhoopDailySummary)
async def whoop_daily(
    day: date = Query(..., alias="date"),
    device_id: str = Depends(device_id_header),
    service: WhoopService = Depends(get_whoop_service),
) -> WhoopDailySummary:
    try:
        return await service.daily_summary(device_id, day)
    except WhoopError as error:
        raise _http_error(error) from error


@router.post("/api/v1/whoop/disconnect", response_model=WhoopStatusResponse)
async def whoop_disconnect(
    device_id: str = Depends(device_id_header),
    service: WhoopService = Depends(get_whoop_service),
) -> WhoopStatusResponse:
    await service.disconnect(device_id)
    return WhoopStatusResponse(configured=service.configured, connected=False)
