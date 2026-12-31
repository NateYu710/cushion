"""NVIDIA API 구현. OpenAI 호환 형식이고 Nemotron과 GLM이 함께 쓴다."""

import asyncio
from typing import Any

import httpx2

from app.model import Completion, Failure, ModelError

URL = "https://integrate.api.nvidia.com/v1/chat/completions"
# 생각한 글도 이 길이에 들어간다. GLM의 기본값 1024로는 답이 끊길 수 있다.
MAX_TOKENS = 4096


class NvidiaModel:
    def __init__(
        self,
        *,
        api_key: str,
        model: str,
        options: dict[str, Any],
        transport: httpx2.AsyncBaseTransport | None = None,
    ):
        """options에는 모델마다 다른 요청 값(생각 줄이기)을 넣는다."""
        self._api_key = api_key
        self._model = model
        self._options = options
        self._client = httpx2.AsyncClient(transport=transport, timeout=None)

    async def generate(
        self,
        *,
        system: str,
        prompt: str,
        timeout_seconds: float,
        schema: dict[str, Any] | None = None,
    ) -> Completion:
        # HTTP 오류에는 요청 주소와 헤더가 붙어 있다. except 밖에서 새 오류를 던져 연결을 끊는다.
        # NVIDIA의 요청 형식에서 JSON 형식을 정하는 값을 확인하지 못해 schema는 보내지 않는다.
        # 답 형식은 프롬프트에도 적혀 있고, 부르는 쪽에서 확인한다.
        failure: ModelError
        try:
            async with asyncio.timeout(timeout_seconds):
                response = await self._client.post(
                    URL,
                    headers={"Authorization": f"Bearer {self._api_key}"},
                    json={
                        "model": self._model,
                        "messages": [
                            {"role": "system", "content": system},
                            {"role": "user", "content": prompt},
                        ],
                        "max_tokens": MAX_TOKENS,
                        "stream": False,  # Nemotron은 기본값이 true다
                        **self._options,
                    },
                )
            if response.status_code != 200:
                failure = ModelError.from_status(response.status_code)
            elif answer := _read_answer(body := response.json()):
                usage = body.get("usage") or {}
                return Completion(
                    text=answer,
                    input_tokens=usage.get("prompt_tokens"),
                    output_tokens=usage.get("completion_tokens"),
                )
            else:
                failure = ModelError(Failure.INCOMPLETE)
        except TimeoutError:
            failure = ModelError(Failure.TIMEOUT)
        except UnicodeError:  # 키에 한글 같은 글자가 섞이면 헤더를 만들지 못한다
            failure = ModelError(Failure.KEY)
        except httpx2.TransportError as error:
            failure = ModelError(Failure.CONNECTION, type(error).__name__)
        except Exception as error:
            failure = ModelError(Failure.OTHER, type(error).__name__)
        raise failure

    async def aclose(self) -> None:
        await self._client.aclose()


def _read_answer(body: dict[str, Any]) -> str:
    """답만 꺼낸다. 끝까지 만들지 못했으면 빈 글을 돌려준다."""
    choice = body["choices"][0]
    if choice["finish_reason"] != "stop":
        return ""
    # 생각한 글은 reasoning_content로 따로 온다. 답에 섞여 와도 </think> 뒤만 쓴다.
    answer = (choice["message"]["content"] or "").rsplit("</think>", 1)[-1]
    return "" if "<think>" in answer else answer.strip()
