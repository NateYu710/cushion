"""Gemini 구현. Interactions API를 쓴다."""

import asyncio
import logging
import os

from google import genai
from google.genai import types

from app.model import ModelError

# HTTP 라이브러리의 자세한 로그에는 키가 든 헤더가 나올 수 있어 끈다.
for _name in ("httpx", "httpx2", "httpcore", "httpcore2"):
    logging.getLogger(_name).setLevel(logging.WARNING)


class GeminiModel:
    def __init__(self, *, api_key: str, model: str, async_client_args: dict | None = None):
        if not api_key:
            raise ModelError("API 키가 없습니다")
        # 이 값이 켜져 있으면 SDK가 헤더(API 키)와 고객 메시지를 로그에 남긴다.
        os.environ.pop("GOOGLE_GENAI_DEBUG", None)
        self._model = model
        self._client = genai.Client(
            api_key=api_key,
            enterprise=False,
            http_options=types.HttpOptions(
                # SDK는 기본으로 여러 번 재시도한다. 제한 시간은 부르는 쪽이 정하므로 끈다.
                retry_options=types.HttpRetryOptions(attempts=1),
                async_client_args=async_client_args,
            ),
        ).aio

    async def generate(self, *, system: str, prompt: str, timeout_seconds: float) -> str:
        # SDK 오류에는 요청 주소와 헤더가 붙어 있다. except 밖에서 새 오류를 던져 연결을 끊는다.
        failure: ModelError
        try:
            async with asyncio.timeout(timeout_seconds):
                result = await self._client.interactions.create(
                    model=self._model,
                    system_instruction=system,
                    input=prompt,
                    store=False,  # 기본값은 대화를 Google 서버에 저장한다
                    timeout=timeout_seconds + 1,  # 위의 asyncio.timeout이 먼저 끝낸다
                    automatic_continuation=False,
                )
        except TimeoutError:
            failure = ModelError("제한 시간을 넘겼습니다")
        except Exception as error:
            status_code = getattr(error, "status_code", None)
            if status_code is not None and status_code >= 400:
                failure = ModelError("AI API가 오류를 돌려줬습니다", status_code)
            else:
                failure = ModelError(f"AI 호출에 실패했습니다: {type(error).__name__}")
        else:
            if result.status == "completed" and result.output_text:
                return result.output_text
            failure = ModelError("AI가 답을 끝까지 만들지 못했습니다")
        raise failure

    async def aclose(self) -> None:
        await self._client.aclose()
