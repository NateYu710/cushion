"""자동 테스트용 가짜 모델. 실제 API를 부르지 않는다."""

from app.model import Completion, ModelError


class FakeModel:
    def __init__(self, answer: str = "안녕하세요", error: ModelError | None = None):
        self.answer = answer
        self.error = error
        self.calls = 0

    async def generate(self, *, system, prompt, timeout_seconds, schema=None) -> Completion:
        self.calls += 1
        if self.error:
            raise self.error
        return Completion(self.answer)

    async def aclose(self) -> None:
        pass
