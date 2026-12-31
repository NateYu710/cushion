"""AI 모델을 부르는 약속. 회사마다 이 약속에 맞춰 구현한다."""

from typing import Protocol


class ModelError(Exception):
    """모델 호출 실패. API 키, 요청 주소, 보낸 글은 담지 않는다."""

    def __init__(self, reason: str, status_code: int | None = None):
        self.reason = reason
        self.status_code = status_code
        super().__init__(reason if status_code is None else f"{reason} (HTTP {status_code})")


class Model(Protocol):
    async def generate(self, *, system: str, prompt: str, timeout_seconds: float) -> str:
        """답을 돌려준다. 재시도하지 않고, 실패하면 ModelError를 던진다."""
        ...
