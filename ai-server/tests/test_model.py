import asyncio
import json
import logging
import traceback

import httpx2
import pytest

from app import check_key
from app.config import Settings
from app.gemini import GeminiModel
from app.model import ModelError
from conftest import FAKE_KEY
from fake_model import FakeModel

PROMPT = "고객 질문"
COMPLETED = {
    "id": "",
    "object": "interaction",
    "status": "completed",
    "steps": [{"type": "model_output", "content": [{"type": "text", "text": "안녕하세요"}]}],
}


def call(handler, timeout_seconds=5):
    """진짜 SDK를 쓰되 네트워크 자리에 handler를 끼운다."""

    async def run():
        model = GeminiModel(
            api_key=FAKE_KEY,
            model="test-model",
            async_client_args={"transport": httpx2.MockTransport(handler)},
        )
        try:
            return await model.generate(
                system="규칙", prompt=PROMPT, timeout_seconds=timeout_seconds
            )
        finally:
            await model.aclose()

    return asyncio.run(run())


def test_gemini에_저장하지_않도록_보내고_답을_받는다():
    requests = []

    def handler(request):
        requests.append(request)
        return httpx2.Response(200, json=COMPLETED)

    assert call(handler) == "안녕하세요"
    (request,) = requests
    body = json.loads(request.content)
    assert body["model"] == "test-model"
    assert body["system_instruction"] == "규칙"
    assert body["store"] is False
    assert FAKE_KEY not in str(request.url)


def leak_error(request):
    raise httpx2.ConnectError(f"{request.url} {FAKE_KEY}", request=request)


@pytest.mark.parametrize(
    ("handler", "status_code"),
    [
        (lambda r: httpx2.Response(400, json={"error": {"message": f"bad {FAKE_KEY}"}}), 400),
        (lambda r: httpx2.Response(429, json={"error": {"message": f"slow {FAKE_KEY}"}}), 429),
        (lambda r: httpx2.Response(503, text=FAKE_KEY), 503),
        (lambda r: httpx2.Response(200, text=f"not json {FAKE_KEY}"), None),
        (lambda r: httpx2.Response(200, json=COMPLETED | {"status": "incomplete"}), None),
        (leak_error, None),
    ],
)
def test_실패는_한_번만_부르고_키와_주소를_숨긴다(monkeypatch, caplog, capfd, handler, status_code):
    monkeypatch.setenv("GOOGLE_GENAI_DEBUG", "true")
    calls = []

    def counting(request):
        calls.append(request)
        return handler(request)

    with caplog.at_level(logging.DEBUG), pytest.raises(ModelError) as caught:
        call(counting)

    output = capfd.readouterr()
    shown = "".join(traceback.format_exception(caught.value))
    everything = shown + caplog.text + output.out + output.err
    assert len(calls) == 1
    assert caught.value.status_code == status_code
    assert caught.value.__context__ is None
    assert FAKE_KEY not in everything
    assert "generativelanguage" not in everything
    assert PROMPT not in everything


def test_제한_시간을_넘기면_멈춘다():
    async def slow(request):
        await asyncio.sleep(5)
        return httpx2.Response(200, json=COMPLETED)

    with pytest.raises(ModelError, match="제한 시간"):
        call(slow, timeout_seconds=0.05)


def test_키가_없으면_gemini를_만들지_않는다():
    with pytest.raises(ModelError, match="키가 없습니다"):
        GeminiModel(api_key="", model="test-model")


def test_키_확인은_성공과_시간만_보여준다(capsys):
    assert asyncio.run(check_key.check(FakeModel(answer="비밀 답변"), 1))
    output = capsys.readouterr().out
    assert output.startswith("성공 (")
    assert "비밀 답변" not in output


def test_키_확인이_실패하면_이유를_보여준다(capsys):
    model = FakeModel(error=ModelError("AI API가 오류를 돌려줬습니다", 429))
    assert not asyncio.run(check_key.check(model, 1))
    assert "무료 사용량" in capsys.readouterr().out


def test_키가_없으면_키_확인은_부르지_않고_멈춘다(monkeypatch):
    monkeypatch.setattr(check_key, "Settings", lambda: Settings())
    with pytest.raises(SystemExit, match="GEMINI_API_KEY가 없습니다"):
        check_key.main()
