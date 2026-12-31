"""골드셋의 질문을 AI에 보내고 답을 저장한다: python -m eval.run --model gemini

이미 저장한 문항은 건너뛰므로 중간에 멈춰도 같은 명령으로 이어서 한다.
"""

import argparse
import asyncio
import json
import sys
import time
from datetime import datetime

from app.config import MODEL_NAMES, Settings
from app.model import Completion, Failure, Model, ModelError
from app.models import create_model
from app.reply import ask_once
from app.wiki import load_wiki
from eval.data import RESULTS_DIR, load_faqs, load_goldset, read_jsonl, to_request

# 문항이 아니라 설정이나 한도 문제다. 더 보내지 않고 멈춘다.
STOP = {Failure.KEY, Failure.QUOTA, Failure.MODEL_NOT_FOUND, Failure.REJECTED}


class Recorder:
    """형식이 틀린 답도 살펴볼 수 있게 모델의 답을 그대로 남긴다."""

    def __init__(self, model: Model):
        self._model = model
        self.completion: Completion | None = None

    async def generate(self, **kwargs) -> Completion:
        self.completion = None
        self.completion = await self._model.generate(**kwargs)
        return self.completion

    async def aclose(self) -> None:
        await self._model.aclose()


async def run(args: argparse.Namespace) -> None:
    settings = Settings()
    if not settings.api_key(args.model):
        sys.exit(f"{args.model}의 API 키가 없습니다.")
    wiki = load_wiki(settings.wiki_dir)
    faqs = [faq for faq, _ in load_faqs()]
    path = RESULTS_DIR / args.run / "answers.jsonl"
    path.parent.mkdir(parents=True, exist_ok=True)
    last = {row["id"]: row for row in read_jsonl(path)}
    done = {
        number
        for number, row in last.items()
        if row["failure"] not in STOP and not (args.retry_failed and row["failure"])
    }
    items = [item for item in load_goldset() if item["id"] not in done]
    if args.ids:
        items = [item for item in items if item["id"] in args.ids]

    model = Recorder(create_model(settings, args.model))
    try:
        for index, item in enumerate(items):
            used = sum(len(read_jsonl(file)) for file in RESULTS_DIR.glob("*/answers.jsonl"))
            if used >= args.max_calls:
                sys.exit(f"지금까지 {used}번 불러 정한 횟수에 닿았습니다.")
            if index:
                await asyncio.sleep(args.interval)
            row = {
                "id": item["id"],
                "model": getattr(settings, f"{args.model}_model"),
                "at": datetime.now().isoformat(timespec="seconds"),
                "response": None,
                "failure": None,
                "error": None,
            }
            started = time.perf_counter()
            try:
                response, _ = await ask_once(model, wiki, to_request(item, faqs), args.timeout)
                row["response"] = response.model_dump()
            except ModelError as error:
                row["failure"], row["error"] = error.failure, str(error)
            row["seconds"] = round(time.perf_counter() - started, 2)
            completion = model.completion
            row["raw"] = completion.text if completion and row["failure"] else None
            for name in ("input_tokens", "cached_tokens", "output_tokens", "thought_tokens"):
                row[name] = getattr(completion, name, None)
            with path.open("a", encoding="utf-8", newline="\n") as file:
                file.write(json.dumps(row, ensure_ascii=False) + "\n")
            print(f"{item['id']}번: {row['error'] or '답 받음'}, {row['seconds']}초", flush=True)
            if row["failure"] in STOP:
                sys.exit("문항을 더 보내지 않고 멈췄습니다.")
    finally:
        await model.aclose()


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m eval.run")
    parser.add_argument("--model", choices=MODEL_NAMES, required=True)
    parser.add_argument("--run", help="결과 폴더 이름. 기본값은 모델 별칭-1")
    parser.add_argument("--ids", type=int, nargs="*", help="이 번호만 보낸다")
    parser.add_argument(
        "--retry-failed", action="store_true", help="답을 받지 못한 문항을 한 번 더 보낸다"
    )
    parser.add_argument("--timeout", type=float, default=30)
    parser.add_argument("--interval", type=float, default=6, help="문항 사이에 쉬는 시간(초)")
    parser.add_argument("--max-calls", type=int, default=150, help="모든 결과를 합친 호출 횟수")
    args = parser.parse_args()
    args.run = args.run or f"{args.model}-1"
    asyncio.run(run(args))


if __name__ == "__main__":
    main()
