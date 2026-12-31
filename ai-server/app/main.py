"""FastAPI 앱."""

from fastapi import FastAPI

from app.config import Settings
from app.wiki import Wiki


def create_app(settings: Settings, wiki: Wiki) -> FastAPI:
    app = FastAPI(title="Cushion AI Server")

    @app.get("/health")
    def health() -> dict:
        return {
            "status": "ok",
            "documentCount": wiki.document_count,
            "model": settings.gemini_model,
            "hasApiKey": settings.has_api_key,
        }

    return app
