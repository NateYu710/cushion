"""서버 실행: python -m app"""

import logging
import sys

import uvicorn
from pydantic import ValidationError

from app.config import Settings
from app.main import create_app
from app.wiki import WikiError, load_wiki

logger = logging.getLogger("app")


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(levelname)s: %(message)s")
    try:
        settings = Settings()
        wiki = load_wiki(settings.wiki_dir)
    except (ValidationError, WikiError) as error:
        logger.error("서버를 켜지 못했습니다. %s", error)
        sys.exit(1)

    logger.info("위키 문서 %d개를 읽었습니다. 모델: %s", wiki.document_count, settings.ai_model)
    if not settings.api_key(settings.ai_model):
        logger.warning("%s의 API 키가 없습니다. 서버는 켜지지만 AI를 부를 수 없습니다.", settings.ai_model)
    uvicorn.run(create_app(settings, wiki), host="127.0.0.1", port=8000)


if __name__ == "__main__":
    main()
