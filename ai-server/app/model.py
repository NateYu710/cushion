"""AI 모델을 부르는 약속. 회사마다 이 약속에 맞춰 구현한다."""

from dataclasses import dataclass
from enum import StrEnum
from typing import Any, Protocol


class Failure(StrEnum):
    KEY = "키 오류"
    QUOTA = "한도 초과"
    MODEL_NOT_FOUND = "모델 없음"
    TIMEOUT = "시간 초과"
    REJECTED = "요청 형식 거절"
    CONNECTION = "연결 실패"
    INCOMPLETE = "답이 비었거나 끊김"
    SERVER = "AI 서버 오류"
    FORMAT = "답 형식 오류"
    OTHER = "알 수 없는 오류"


_BY_STATUS = {
    400: Failure.REJECTED,
    401: Failure.KEY,
    402: Failure.QUOTA,
    403: Failure.KEY,
    404: Failure.MODEL_NOT_FOUND,
    422: Failure.REJECTED,
    429: Failure.QUOTA,
}


class ModelError(Exception):
    """모델 호출 실패. API 키, 요청 주소, 보낸 글은 담지 않는다."""

    def __init__(self, failure: Failure, detail: str = ""):
        self.failure = failure
        super().__init__(f"{failure} ({detail})" if detail else str(failure))

    @classmethod
    def from_status(cls, status_code: int) -> "ModelError":
        default = Failure.SERVER if status_code >= 500 else Failure.OTHER
        return cls(_BY_STATUS.get(status_code, default), f"HTTP {status_code}")


@dataclass(frozen=True)
class Completion:
    """토큰 수는 AI API가 알려준 값이다. 알려주지 않으면 None이다."""

    text: str
    input_tokens: int | None = None
    cached_tokens: int | None = None
    output_tokens: int | None = None
    thought_tokens: int | None = None


class Model(Protocol):
    async def generate(
        self,
        *,
        system: str,
        prompt: str,
        timeout_seconds: float,
        schema: dict[str, Any] | None = None,
    ) -> Completion:
        """답을 돌려준다. 재시도하지 않고, 실패하면 ModelError를 던진다.

        schema를 주면 그 JSON 형식으로 답하게 한다. 지키지 못하는 모델도 있으므로
        부르는 쪽에서 형식을 확인한다.
        """
        ...

    async def aclose(self) -> None: ...
