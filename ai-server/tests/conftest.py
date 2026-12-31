from pathlib import Path

import pytest

from app.config import Settings

WIKI_DIR = Path(__file__).resolve().parents[2] / "wiki"
FAKE_KEY = "test-secret-key-1234"


@pytest.fixture(autouse=True)
def no_real_settings(monkeypatch):
    """내 PC의 .env와 환경변수에 있는 진짜 키를 테스트가 읽지 않게 한다."""
    monkeypatch.setitem(Settings.model_config, "env_file", None)
    for name in ("GEMINI_API_KEY", "GOOGLE_API_KEY", "GEMINI_MODEL", "AI_TIMEOUT_SECONDS", "WIKI_DIR"):
        monkeypatch.delenv(name, raising=False)
