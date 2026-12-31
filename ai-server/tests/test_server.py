import logging

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

import app.__main__ as server
from app.config import Settings
from app.main import create_app
from app.wiki import load_wiki
from conftest import FAKE_KEY, WIKI_DIR


@pytest.mark.parametrize(("key", "expected"), [("", False), ("  ", False), (FAKE_KEY, True)])
def test_health는_정해진_네_가지만_돌려준다(key, expected):
    settings = Settings(gemini_api_key=key)
    response = TestClient(create_app(settings, load_wiki(WIKI_DIR))).get("/health")

    assert response.status_code == 200
    assert response.json() == {
        "status": "ok",
        "documentCount": 10,
        "model": "gemini-3.5-flash-lite",
        "hasApiKey": expected,
    }
    assert FAKE_KEY not in response.text


@pytest.mark.parametrize("key", ["", FAKE_KEY])
def test_키가_없어도_켜지고_로그에_키가_없다(monkeypatch, caplog, key):
    started = []
    monkeypatch.setattr(server.uvicorn, "run", lambda app, **kwargs: started.append(kwargs))
    monkeypatch.setenv("GEMINI_API_KEY", key)
    with caplog.at_level(logging.DEBUG):
        server.main()

    assert started == [{"host": "127.0.0.1", "port": 8000}]
    assert ("GEMINI_API_KEY가 없습니다" in caplog.text) == (key == "")
    assert FAKE_KEY not in caplog.text


def test_위키가_없으면_이유를_남기고_멈춘다(monkeypatch, caplog, tmp_path):
    monkeypatch.setenv("WIKI_DIR", str(tmp_path))
    with pytest.raises(SystemExit):
        server.main()
    assert "위키 폴더가 없습니다" in caplog.text


def test_env_파일을_읽고_빈_칸은_기본값을_쓴다(tmp_path):
    env_file = tmp_path / ".env"
    env_file.write_text(
        f"GEMINI_API_KEY={FAKE_KEY}\nGEMINI_MODEL=other-model\nAI_TIMEOUT_SECONDS=\nWIKI_DIR=\n",
        encoding="utf-8-sig",
    )
    settings = Settings(_env_file=env_file)

    assert settings.gemini_api_key.get_secret_value() == FAKE_KEY
    assert settings.gemini_model == "other-model"
    assert settings.ai_timeout_seconds == 10
    assert settings.wiki_dir == WIKI_DIR
    assert FAKE_KEY not in repr(settings)


def test_설정_오류에_입력값이_나오지_않는다(tmp_path):
    env_file = tmp_path / ".env"
    # 키를 다른 칸에 잘못 넣었거나 이름을 잘못 적은 경우
    env_file.write_text(
        f"AI_TIMEOUT_SECONDS={FAKE_KEY}\nGEMINI_API_KEYS={FAKE_KEY}\n", encoding="utf-8"
    )
    with pytest.raises(ValidationError) as caught:
        Settings(_env_file=env_file)
    assert "ai_timeout_seconds" in str(caught.value)
    assert FAKE_KEY not in str(caught.value)
