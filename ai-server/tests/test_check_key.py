import sys

import pytest

from app import check_key
from app.model import Failure, ModelError
from conftest import FAKE_KEY
from fake_model import FakeModel


@pytest.fixture
def fakes(monkeypatch):
    models = {name: FakeModel(answer="비밀 답변") for name in ("nemotron", "glm", "gemini")}
    monkeypatch.setattr(check_key, "create_model", lambda settings, name: models[name])
    return models


def run(monkeypatch, capsys, *args):
    monkeypatch.setattr(sys, "argv", ["check_key", *args])
    with pytest.raises(SystemExit) as caught:
        check_key.main()
    return caught.value.code, capsys.readouterr().out.splitlines()


def test_하나가_실패해도_나머지를_계속_확인한다(monkeypatch, capsys, fakes):
    monkeypatch.setenv("NVIDIA_API_KEY", FAKE_KEY)
    monkeypatch.setenv("GEMINI_API_KEY", FAKE_KEY)
    fakes["nemotron"].error = ModelError(Failure.QUOTA, "HTTP 429")

    code, lines = run(monkeypatch, capsys)

    assert code == 1
    assert lines[0].startswith("nemotron: 실패 - 한도 초과 (HTTP 429), ")
    assert lines[1].startswith("glm: 성공, ")
    assert lines[2].startswith("gemini: 성공, ")
    assert "비밀 답변" not in "".join(lines)


def test_키가_없는_모델은_부르지_않는다(monkeypatch, capsys, fakes):
    monkeypatch.setenv("GEMINI_API_KEY", FAKE_KEY)

    code, lines = run(monkeypatch, capsys)

    assert code == 1
    assert lines[:2] == ["nemotron: 키 없음", "glm: 키 없음"]
    assert [fakes[name].calls for name in ("nemotron", "glm", "gemini")] == [0, 0, 1]


def test_모델_하나만_확인한다(monkeypatch, capsys, fakes):
    monkeypatch.setenv("NVIDIA_API_KEY", FAKE_KEY)

    code, lines = run(monkeypatch, capsys, "glm")

    assert code == 0
    assert len(lines) == 1 and lines[0].startswith("glm: 성공, ")
    assert fakes["nemotron"].calls == 0
