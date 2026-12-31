"""FastAPI 앱."""

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.config import MODEL_NAMES, Settings
from app.model import Failure, Model, ModelError
from app.models import create_model
from app.reply import ReplyRequest, ReplyResponse, reply
from app.wiki import Wiki

logger = logging.getLogger(__name__)


def create_app(settings: Settings, wiki: Wiki, model: Model | None = None) -> FastAPI:
    """model은 테스트에서만 넣는다. 비우면 설정에서 고른 모델을 만든다."""

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        app.state.model = model
        if model is None and settings.api_key(settings.ai_model):
            app.state.model = create_model(settings, settings.ai_model)
        yield
        if app.state.model:
            await app.state.model.aclose()

    app = FastAPI(title="Cushion AI Server", lifespan=lifespan)

    @app.exception_handler(RequestValidationError)
    async def invalid_request(_: Request, error: RequestValidationError) -> JSONResponse:
        # 기본 응답에는 받은 글이 그대로 들어가므로 어디가 틀렸는지만 돌려준다.
        fields = [".".join(map(str, item["loc"])) for item in error.errors()]
        return JSONResponse({"error": "INVALID_REQUEST", "fields": fields}, status_code=422)

    @app.exception_handler(ModelError)
    async def ai_failed(_: Request, error: ModelError) -> JSONResponse:
        return JSONResponse({"error": "AI_FAILED"}, status_code=503)

    @app.get("/health")
    def health() -> dict:
        return {
            "model": settings.ai_model,
            "hasApiKey": {name: bool(settings.api_key(name)) for name in MODEL_NAMES},
        }

    @app.post("/reply")
    async def post_reply(body: ReplyRequest, request: Request) -> ReplyResponse:
        chosen = request.app.state.model
        if chosen is None:
            logger.warning("reply 실패: %s의 API 키가 없습니다.", settings.ai_model)
            raise ModelError(Failure.KEY)
        return await reply(chosen, wiki, body)

    return app
