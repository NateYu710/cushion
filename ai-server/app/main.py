"""FastAPI 앱."""

from fastapi import FastAPI

from app.config import MODEL_NAMES, Settings
from app.wiki import Wiki


def create_app(settings: Settings, wiki: Wiki) -> FastAPI:
    app = FastAPI(title="Cushion AI Server")
    app.state.wiki = wiki

    @app.get("/health")
    def health() -> dict:
        return {
            "model": settings.ai_model,
            "hasApiKey": {name: bool(settings.api_key(name)) for name in MODEL_NAMES},
        }

    return app
