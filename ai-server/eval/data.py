"""평가에 쓰는 골드셋, FAQ, 결과 파일을 읽는다."""

import json
import re
import sys
from pathlib import Path
from typing import Any

from app.config import SERVER_DIR
from app.reply import Faq, HistoryMessage, ReplyRequest

EVAL_DIR = SERVER_DIR / "eval"
RESULTS_DIR = EVAL_DIR / "results"
GOLDSET_FILE = EVAL_DIR / "goldset.json"
FAQ_FILE = SERVER_DIR.parent / "docs" / "faq.md"


def load_goldset() -> list[dict[str, Any]]:
    if not GOLDSET_FILE.exists():
        # 기능 브랜치에는 정답이 든 골드셋을 두지 않는다. (eval/README.md 참고)
        sys.exit(f"골드셋이 없습니다: {GOLDSET_FILE.name}")
    return json.loads(GOLDSET_FILE.read_text(encoding="utf-8"))


def load_faqs() -> list[tuple[Faq, str]]:
    """FAQ와 그 근거가 되는 정책 문서 제목을 번호 순서로 돌려준다."""
    faqs, category = [], ""
    for line in FAQ_FILE.read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            category = line[3:]
        elif re.match(r"\| \d+ \|", line):
            number, _, question, answer, source = [cell.strip() for cell in line.split("|")[1:-1]]
            faq = Faq(faqId=int(number), category=category, question=question, answer=answer)
            faqs.append((faq, source.split(":")[0]))
    return faqs


def to_request(item: dict[str, Any], faqs: list[Faq]) -> ReplyRequest:
    """AI에게는 질문과 앞 대화만 보낸다. 정답과 채점 기준은 넣지 않는다."""
    return ReplyRequest(
        question=item["question"],
        history=[HistoryMessage(**message) for message in item["history"]],
        faqs=faqs,
    )


def read_jsonl(path: Path) -> list[dict[str, Any]]:
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
