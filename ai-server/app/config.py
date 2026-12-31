"""환경변수와 ai-server/.env에서 설정을 읽는다."""

from pathlib import Path
from typing import Literal, get_args

from pydantic import Field, SecretStr, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

ModelName = Literal["nemotron", "glm", "gemini"]
MODEL_NAMES: tuple[ModelName, ...] = get_args(ModelName)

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

    ai_model: ModelName = "nemotron"
    nvidia_api_key: SecretStr = SecretStr("")
    gemini_api_key: SecretStr = SecretStr("")
    nemotron_model: str = "nvidia/nemotron-3-ultra-550b-a55b"
    glm_model: str = "z-ai/glm-5.3-flash"
    gemini_model: str = "gemini-3.5-flash-lite"
    ai_timeout_seconds: float = Field(default=10, gt=0)
    wiki_dir: Path = Path("../wiki")

    @field_validator("nvidia_api_key", "gemini_api_key")
    @classmethod
    def strip_key(cls, value: SecretStr) -> SecretStr:
        return SecretStr(value.get_secret_value().strip())

    @field_validator("wiki_dir")
    @classmethod
    def resolve_wiki_dir(cls, value: Path) -> Path:
        return (SERVER_DIR / value).resolve()

    def api_key(self, name: ModelName) -> str:
        key = self.gemini_api_key if name == "gemini" else self.nvidia_api_key
        return key.get_secret_value()
