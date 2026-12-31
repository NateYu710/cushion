"""환경변수와 ai-server/.env에서 설정을 읽는다."""

from pathlib import Path

from pydantic import Field, SecretStr, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

SERVER_DIR = Path(__file__).resolve().parent.parent


class Settings(BaseSettings):
    # 이름을 잘못 적은 키가 오류 문구에 나오지 않도록 모르는 항목은 무시하고, 입력값도 숨긴다.
    model_config = SettingsConfigDict(
        env_file=SERVER_DIR / ".env",
        env_file_encoding="utf-8-sig",
        env_ignore_empty=True,
        extra="ignore",
        hide_input_in_errors=True,
    )

    gemini_api_key: SecretStr = SecretStr("")
    gemini_model: str = "gemini-3.5-flash-lite"
    ai_timeout_seconds: float = Field(default=10, gt=0)
    wiki_dir: Path = Path("../wiki")

    @field_validator("gemini_api_key")
    @classmethod
    def strip_key(cls, value: SecretStr) -> SecretStr:
        return SecretStr(value.get_secret_value().strip())

    @field_validator("wiki_dir")
    @classmethod
    def resolve_wiki_dir(cls, value: Path) -> Path:
        return (SERVER_DIR / value).resolve()

    @property
    def has_api_key(self) -> bool:
        return bool(self.gemini_api_key.get_secret_value())
