"""별칭(nemotron, glm, gemini)에 맞는 모델을 만든다."""

import logging

from app.config import ModelName, Settings
from app.gemini import GeminiModel
from app.model import Model
from app.nvidia import NvidiaModel

# HTTP 라이브러리의 자세한 로그에는 키가 든 헤더가 나올 수 있어 끈다.
for _name in ("httpx", "httpx2", "httpcore", "httpcore2"):
    logging.getLogger(_name).setLevel(logging.WARNING)

# 생각하는 시간을 줄이는 값. GLM은 끌 수 없어 가장 낮은 값을 쓴다.
NEMOTRON_OPTIONS = {"chat_template_kwargs": {"enable_thinking": False}}
GLM_OPTIONS = {"reasoning_effort": "low"}


def create_model(settings: Settings, name: ModelName) -> Model:
    api_key = settings.api_key(name)
    if name == "nemotron":
        return NvidiaModel(
            api_key=api_key, model=settings.nemotron_model, options=NEMOTRON_OPTIONS
        )
    if name == "glm":
        return NvidiaModel(api_key=api_key, model=settings.glm_model, options=GLM_OPTIONS)
    return GeminiModel(api_key=api_key, model=settings.gemini_model)
