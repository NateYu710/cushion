import asyncio
import json
import logging
import traceback

import httpx2
import pytest

import app.models as models
from app.config import Settings
from app.gemini import GeminiModel
from app.model import Failure, ModelError
from app.nvidia import NvidiaModel
from conftest import FAKE_KEY

PROMPT = "고객 질문"
GEMINI_OK = {
    "id": "",
    "object": "interaction",
    "status": "completed",
    "steps": [{"type": "model_output", "content": [{"type": "text", "text": "안녕하세요"}]}],
}


def nvidia_body(content="안녕하세요", finish_reason="stop", **message):
    message = {"role": "assistant", "content": content, **message}
    return {"choices": [{"index": 0, "message": message, "finish_reason": finish_reason}]}


def call(monkeypatch, name, handler, timeout_seconds=5, key=FAKE_KEY):
    """설정으로 진짜 구현을 만들고 네트워크 자리에만 handler를 끼운다."""
    transport = httpx2.MockTransport(handler)
    monkeypatch.setattr(
        models, "NvidiaModel", lambda **kwargs: NvidiaModel(**kwargs, transport=transport)
    )
    monkeypatch.setattr(
        models,
        "GeminiModel",
        lambda **kwargs: GeminiModel(**kwargs, async_client_args={"transport": transport}),
    )
    settings = Settings(nvidia_api_key=key, gemini_api_key=key)

    async def run():
        model = models.create_model(settings, name)
        try:
            return await model.generate(
                system="규칙", prompt=PROMPT, timeout_seconds=timeout_seconds
            )
        finally:
            await model.aclose()

    return asyncio.run(run())


@pytest.mark.parametrize(
    ("name", "model_id", "options"),
    [
        (
            "nemotron",
            "nvidia/nemotron-3-ultra-550b-a55b",
            {"chat_template_kwargs": {"enable_thinking": False}},
        ),
        ("glm", "z-ai/glm-5.3-flash", {"reasoning_effort": "low"}),
    ],
)
def test_nvidia에_생각을_줄여_보내고_답만_받는다(monkeypatch, name, model_id, options):
    requests = []

    def handler(request):
        requests.append(request)
        return httpx2.Response(200, json=nvidia_body(reasoning_content="생각한 글"))

    assert call(monkeypatch, name, handler).text == "안녕하세요"
    (request,) = requests
    assert str(request.url) == "https://integrate.api.nvidia.com/v1/chat/completions"
    assert request.headers["authorization"] == f"Bearer {FAKE_KEY}"
    assert json.loads(request.content) == {
        "model": model_id,
        "messages": [
            {"role": "system", "content": "규칙"},
            {"role": "user", "content": PROMPT},
        ],
        "max_tokens": 4096,
        "stream": False,
        **options,
    }


def test_gemini에_저장하지_않도록_보내고_답을_받는다(monkeypatch):
    requests = []

    def handler(request):
        requests.append(request)
        return httpx2.Response(200, json=GEMINI_OK)

    assert call(monkeypatch, "gemini", handler).text == "안녕하세요"
    (request,) = requests
    body = json.loads(request.content)
    assert body["model"] == "gemini-3.5-flash-lite"
    assert body["system_instruction"] == "규칙"
    assert body["store"] is False
    assert FAKE_KEY not in str(request.url)


@pytest.mark.parametrize("content", ["<think>생각</think>\n답", "생각</think>답"])
def test_답에_섞인_생각을_뺀다(monkeypatch, content):
    handler = lambda request: httpx2.Response(200, json=nvidia_body(content))
    assert call(monkeypatch, "glm", handler).text == "답"


@pytest.mark.parametrize(
    "body",
    [
        nvidia_body("끊긴 답", finish_reason="length"),
        nvidia_body(None, reasoning_content="생각만 함"),
        nvidia_body("<think>끝나지 않은 생각"),
    ],
)
def test_끝나지_않은_답은_실패다(monkeypatch, body):
    with pytest.raises(ModelError) as caught:
        call(monkeypatch, "glm", lambda request: httpx2.Response(200, json=body))
    assert caught.value.failure == Failure.INCOMPLETE


def leak_error(request):
    raise httpx2.ConnectError(f"{request.url} {FAKE_KEY}", request=request)


def status(code, message=f"error {FAKE_KEY}"):
    return lambda request: httpx2.Response(code, json={"error": {"message": message}})


@pytest.mark.parametrize("name", ["nemotron", "gemini"])
@pytest.mark.parametrize(
    ("handler", "failure"),
    [
        (status(400), Failure.REJECTED),
        (status(401), Failure.KEY),
        (status(403), Failure.KEY),
        (status(404), Failure.MODEL_NOT_FOUND),
        (status(422), Failure.REJECTED),
        (status(429), Failure.QUOTA),
        (lambda request: httpx2.Response(503, text=FAKE_KEY), Failure.SERVER),
        (lambda request: httpx2.Response(200, text=f"not json {FAKE_KEY}"), Failure.OTHER),
        (leak_error, Failure.CONNECTION),
    ],
)
def test_실패는_한_번만_부르고_키와_주소를_숨긴다(
    monkeypatch, caplog, capfd, name, handler, failure
):
    monkeypatch.setenv("GOOGLE_GENAI_DEBUG", "true")
    calls = []

    def counting(request):
        calls.append(request)
        return handler(request)

    with caplog.at_level(logging.DEBUG), pytest.raises(ModelError) as caught:
        call(monkeypatch, name, counting)

    output = capfd.readouterr()
    shown = "".join(traceback.format_exception(caught.value))
    everything = shown + caplog.text + output.out + output.err
    assert len(calls) == 1
    assert caught.value.failure == failure
    assert caught.value.__context__ is None
    assert FAKE_KEY not in everything
    assert "googleapis" not in everything
    assert "integrate.api" not in everything
    assert PROMPT not in everything


def test_gemini의_잘못된_키는_400이어도_키_오류다(monkeypatch):
    handler = status(400, "API key not valid. Please pass a valid API key.")
    with pytest.raises(ModelError) as caught:
        call(monkeypatch, "gemini", handler)
    assert caught.value.failure == Failure.KEY


@pytest.mark.parametrize("name", ["glm", "gemini"])
def test_키에_한글이_섞이면_키_오류다(monkeypatch, name):
    with pytest.raises(ModelError) as caught:
        call(monkeypatch, name, status(500), key="잘못된키")
    assert caught.value.failure == Failure.KEY


@pytest.mark.parametrize("name", ["nemotron", "gemini"])
def test_제한_시간을_넘기면_멈춘다(monkeypatch, name):
    async def slow(request):
        await asyncio.sleep(5)

    with pytest.raises(ModelError) as caught:
        call(monkeypatch, name, slow, timeout_seconds=0.05)
    assert caught.value.failure == Failure.TIMEOUT


def test_키가_비면_gemini를_만들지_않는다(monkeypatch):
    # SDK가 다른 환경변수의 키를 대신 쓰지 않게 한다
    monkeypatch.setenv("GOOGLE_API_KEY", FAKE_KEY)
    with pytest.raises(ModelError):
        GeminiModel(api_key="", model="test-model")
