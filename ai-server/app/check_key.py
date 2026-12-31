"""API 키 확인: python -m app.check_key [nemotron|glm|gemini]

모델마다 짧은 문장 하나를 보내고 성공했는지와 걸린 시간만 보여준다.
"""

import argparse
import asyncio
import sys
import time
from collections.abc import Sequence

from pydantic import ValidationError

from app.config import MODEL_NAMES, ModelName, Settings
from app.model import ModelError
from app.models import create_model


async def check(settings: Settings, name: ModelName) -> bool:
    if not settings.api_key(name):
        print(f"{name}: 키 없음")
        return False
    model = create_model(settings, name)
    started = time.perf_counter()
    try:
        await model.generate(
            system="한 단어로 답한다.", prompt="안녕", timeout_seconds=settings.ai_timeout_seconds
        )
        result = "성공"
    except ModelError as error:
        result = f"실패 - {error}"
    finally:
        elapsed = time.perf_counter() - started
        await model.aclose()
    print(f"{name}: {result}, {elapsed:.2f}초", flush=True)
    return result == "성공"


async def check_all(settings: Settings, names: Sequence[ModelName]) -> bool:
    return all([await check(settings, name) for name in names])


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m app.check_key", description="API 키 확인")
    parser.add_argument("model", nargs="?", choices=MODEL_NAMES, help="비우면 세 모델 모두")
    chosen = parser.parse_args().model
    try:
        settings = Settings()
    except ValidationError as error:
        sys.exit(f"설정을 읽지 못했습니다. {error}")
    names = (chosen,) if chosen else MODEL_NAMES
    sys.exit(0 if asyncio.run(check_all(settings, names)) else 1)


if __name__ == "__main__":
    main()
