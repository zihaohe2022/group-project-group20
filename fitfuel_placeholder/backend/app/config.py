from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parents[1]


# 195B Weeks 3-4: Environment-backed settings keep the OpenAI key outside Android and source control.
class Settings(BaseSettings):
    openai_api_key: str | None = None
    openai_model: str = "gpt-5.6"
    openai_enabled: bool = True

    # Hardware integration: WHOOP OAuth credentials stay server-side, like the OpenAI key.
    whoop_client_id: str | None = None
    whoop_client_secret: str | None = None
    # Must exactly match a Redirect URL registered in the WHOOP Developer Dashboard.
    whoop_redirect_uri: str = "http://localhost:8000/auth/whoop/callback"
    # Per-device WHOOP tokens are kept in a local, git-ignored JSON file.
    whoop_token_file: str = str(BACKEND_DIR / ".whoop_tokens.json")
    whoop_api_base: str = "https://api.prod.whoop.com/developer"
    whoop_oauth_base: str = "https://api.prod.whoop.com/oauth/oauth2"

    model_config = SettingsConfigDict(
        # 195B Week 10: Resolve the file relative to backend/, not the shell working directory.
        env_file=BACKEND_DIR / ".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )


# 195B Weeks 3-4: Cached settings are shared across requests.
@lru_cache
def get_settings() -> Settings:
    return Settings()
