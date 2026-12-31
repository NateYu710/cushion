"""API 키 확인: python -m app.check_key

Gemini에 짧은 문장 하나를 보내고 성공했는지와 걸린 시간만 보여준다.
"""

import asyncio
import sys
import time

from pydantic import ValidationError

from app.config import Settings
from app.gemini import GeminiModel
from app.model import Model, ModelError

HINTS = {
    400: "키나 모델 이름이 맞는지 확인하세요.",
    401: "키가 맞는지 확인하세요.",
    403: "키가 맞는지, 이 모델을 쓸 수 있는 키인지 확인하세요.",
    404: "GEMINI_MODEL의 모델 이름을 확인하세요.",
    429: "무료 사용량을 넘겼습니다. 잠시 뒤 다시 해 보세요.",
}


async def check(model: Model, timeout_seconds: float) -> bool:
    started = time.perf_counter()
    try:
        await model.generate(
            system="한 단어로 답한다.", prompt="안녕", timeout_seconds=timeout_seconds
        )
    except ModelError as error:
        elapsed = time.perf_counter() - started
        print(f"실패 ({elapsed:.2f}초): {error}. {HINTS.get(error.status_code, '')}".rstrip())
        return False
    print(f"성공 ({time.perf_counter() - started:.2f}초)")
    return True


async def run(settings: Settings) -> bool:
    model = GeminiModel(
        api_key=settings.gemini_api_key.get_secret_value(), model=settings.gemini_model
    )
    try:
        return await check(model, settings.ai_timeout_seconds)
    finally:
        await model.aclose()


def main() -> None:
    try:
        settings = Settings()
    except ValidationError as error:
        sys.exit(f"설정을 읽지 못했습니다. {error}")
    if not settings.has_api_key:
        sys.exit("GEMINI_API_KEY가 없습니다. ai-server/.env에 키를 넣으세요.")
    sys.exit(0 if asyncio.run(run(settings)) else 1)


if __name__ == "__main__":
    main()
