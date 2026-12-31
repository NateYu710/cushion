"""Gemini 구현. Interactions API를 쓴다."""

import asyncio
import os
from typing import Any

from google import genai
from google.genai import types

from app.model import Completion, Failure, ModelError


class GeminiModel:
    def __init__(self, *, api_key: str, model: str, async_client_args: dict | None = None):
        if not api_key:  # 비워 두면 SDK가 GOOGLE_API_KEY 환경변수를 대신 쓴다
            raise ModelError(Failure.KEY)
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

    async def generate(
        self,
        *,
        system: str,
        prompt: str,
        timeout_seconds: float,
        schema: dict[str, Any] | None = None,
    ) -> Completion:
        # SDK 오류에는 요청 주소와 헤더가 붙어 있다. except 밖에서 새 오류를 던져 연결을 끊는다.
        failure: ModelError
        options: dict[str, Any] = {}
        if schema:
            options["response_format"] = {
                "type": "text",
                "mime_type": "application/json",
                "schema": schema,
            }
        try:
            async with asyncio.timeout(timeout_seconds):
                result = await self._client.interactions.create(
                    model=self._model,
                    system_instruction=system,
                    input=prompt,
                    store=False,  # 기본값은 대화를 Google 서버에 저장한다
                    timeout=timeout_seconds + 1,  # 위의 asyncio.timeout이 먼저 끝낸다
                    automatic_continuation=False,
                    **options,
                )
        except TimeoutError:
            failure = ModelError(Failure.TIMEOUT)
        except Exception as error:
            status_code = getattr(error, "status_code", None)
            # Gemini는 키가 틀려도 401이 아니라 400을 돌려준다.
            wrong_key = "API_KEY_INVALID" in str(getattr(error, "body", "")) or (
                "API key not valid" in str(error)
            )
            if wrong_key or isinstance(error, UnicodeError):
                failure = ModelError(Failure.KEY)
            elif status_code is not None and status_code >= 400:
                failure = ModelError.from_status(status_code)
            elif type(error).__name__ == "APIConnectionError":
                failure = ModelError(Failure.CONNECTION)
            else:
                failure = ModelError(Failure.OTHER, type(error).__name__)
        else:
            if result.status == "completed" and result.output_text:
                usage = result.usage
                return Completion(
                    text=result.output_text,
                    input_tokens=usage and usage.total_input_tokens,
                    cached_tokens=usage and usage.total_cached_tokens,
                    output_tokens=usage and usage.total_output_tokens,
                    thought_tokens=usage and usage.total_thought_tokens,
                )
            failure = ModelError(Failure.INCOMPLETE)
        raise failure

    async def aclose(self) -> None:
        await self._client.aclose()
