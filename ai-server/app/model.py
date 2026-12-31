"""AI 모델을 부르는 약속. 회사마다 이 약속에 맞춰 구현한다."""

from enum import StrEnum
from typing import Protocol


class Failure(StrEnum):
    KEY = "키 오류"
    QUOTA = "한도 초과"
    MODEL_NOT_FOUND = "모델 없음"
    TIMEOUT = "시간 초과"
    REJECTED = "요청 형식 거절"
    CONNECTION = "연결 실패"
    INCOMPLETE = "답이 비었거나 끊김"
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
        return cls(_BY_STATUS.get(status_code, Failure.OTHER), f"HTTP {status_code}")


class Model(Protocol):
    async def generate(self, *, system: str, prompt: str, timeout_seconds: float) -> str:
        """답을 돌려준다. 재시도하지 않고, 실패하면 ModelError를 던진다."""
        ...

    async def aclose(self) -> None: ...
