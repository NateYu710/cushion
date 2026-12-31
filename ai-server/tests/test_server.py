import logging

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

import app.__main__ as server
from app.config import SERVER_DIR, Settings
from app.main import create_app
from app.wiki import load_wiki
from conftest import FAKE_KEY, WIKI_DIR


@pytest.mark.parametrize(
    ("keys", "expected"),
    [
        ({}, {"nemotron": False, "glm": False, "gemini": False}),
        ({"nvidia_api_key": "  "}, {"nemotron": False, "glm": False, "gemini": False}),
        ({"nvidia_api_key": FAKE_KEY}, {"nemotron": True, "glm": True, "gemini": False}),
        ({"gemini_api_key": FAKE_KEY}, {"nemotron": False, "glm": False, "gemini": True}),
    ],
)
def test_health는_고른_모델과_키가_있는지만_돌려준다(keys, expected):
    app = create_app(Settings(**keys), load_wiki(WIKI_DIR))
    response = TestClient(app).get("/health")

    assert response.status_code == 200
    assert response.json() == {"model": "nemotron", "hasApiKey": expected}
    assert FAKE_KEY not in response.text


@pytest.mark.parametrize("key", ["", FAKE_KEY])
def test_키가_없어도_켜지고_로그에_키가_없다(monkeypatch, caplog, key):
    started = []
    monkeypatch.setattr(server.uvicorn, "run", lambda app, **kwargs: started.append(kwargs))
    monkeypatch.setenv("NVIDIA_API_KEY", key)
    with caplog.at_level(logging.DEBUG):
        server.main()

    assert started == [{"host": "127.0.0.1", "port": 8000}]
    assert ("nemotron의 API 키가 없습니다" in caplog.text) == (key == "")
    assert FAKE_KEY not in caplog.text


def test_위키가_없으면_이유를_남기고_멈춘다(monkeypatch, caplog, tmp_path):
    monkeypatch.setenv("WIKI_DIR", str(tmp_path))
    with pytest.raises(SystemExit):
        server.main()
    assert "위키 폴더가 없습니다" in caplog.text


def test_env_파일을_읽고_빈_칸은_기본값을_쓴다(tmp_path):
    env_file = tmp_path / ".env"
    env_file.write_text(
        f"AI_MODEL=glm\nNVIDIA_API_KEY={FAKE_KEY}\nGEMINI_API_KEY=other-key\n"
        "GEMINI_MODEL=other-model\nGLM_MODEL=\nAI_TIMEOUT_SECONDS=\nWIKI_DIR=\n",
        encoding="utf-8-sig",
    )
    settings = Settings(_env_file=env_file)

    assert settings.ai_model == "glm"
    assert settings.api_key("nemotron") == settings.api_key("glm") == FAKE_KEY
    assert settings.api_key("gemini") == "other-key"
    assert settings.gemini_model == "other-model"
    assert settings.glm_model == "z-ai/glm-5.3-flash"
    assert settings.ai_timeout_seconds == 10
    assert settings.wiki_dir == WIKI_DIR
    assert FAKE_KEY not in repr(settings)


def test_env_example의_이름은_모두_설정에_있다():
    lines = (SERVER_DIR / ".env.example").read_text(encoding="utf-8").splitlines()
    names = {line.split("=")[0].lower() for line in lines if line and not line.startswith("#")}
    assert names == set(Settings.model_fields)


def test_설정_오류에_입력값이_나오지_않는다(tmp_path):
    env_file = tmp_path / ".env"
    # 키를 다른 칸에 잘못 넣었거나 이름을 잘못 적은 경우
    env_file.write_text(f"AI_MODEL={FAKE_KEY}\nNVIDIA_API_KEYS={FAKE_KEY}\n", encoding="utf-8")
    with pytest.raises(ValidationError) as caught:
        Settings(_env_file=env_file)
    assert "ai_model" in str(caught.value)
    assert FAKE_KEY not in str(caught.value)
