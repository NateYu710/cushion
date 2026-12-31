"""사람 평가 화면 만들기: python human-eval/build.py 입력.json 출력.html

입력 모양은 example.json과 같다. 자동 채점 점수처럼 아래에서 고르지 않은 칸은 화면에 넣지 않는다.
문항 순서는 섞고, 번호와 원래 id의 짝은 '출력 이름.key.json'에 따로 저장한다.
"""
import json
import random
import sys
from pathlib import Path

BLOCK = 8  # 한 묶음 문항 수


def main(src, out):
    d = json.loads(Path(src).read_text(encoding="utf-8"))
    rows = list(d["items"])
    ids = [r["id"] for r in rows]
    if len(set(ids)) != len(ids):
        sys.exit("같은 id가 두 번 있어요")
    empty = [r["id"] for r in rows if not r.get("answer")]
    if empty:
        sys.exit(f"봇의 답이 비어 있어요: {empty}")
    random.Random(d["id"]).shuffle(rows)

    items, key, missing = [], [], set()
    for n, r in enumerate(rows, 1):
        chunks = [[c["source"], c["page"]] for c in r.get("gold_chunks", [])]
        sources = [[c["source"], c["page"], bool(c["cited"])] for c in r.get("sources", [])]
        missing |= {f"{c[0]}|{c[1]}" for c in chunks + sources} - set(d["pages"])
        items.append({"n": n, "block": (n - 1) // BLOCK + 1, "genre": r.get("genre", ""),
                      "question": r["question"], "gold": r["gold"], "facts": r.get("facts", []),
                      "gold_chunks": chunks, "answer": r["answer"], "sources": sources})
        key.append({"n": n, "id": r["id"]})

    data = {"id": d["id"], "title": d["title"], "model": d.get("model", ""), "items": items, "pages": d["pages"]}
    blob = json.dumps(data, ensure_ascii=False).replace("<", "\\u003c")
    page = Path(__file__).with_name("template.html").read_text(encoding="utf-8")
    out = Path(out)
    out.write_text(page.replace("/*__DATA__*/null", blob), encoding="utf-8")
    out.with_suffix(".key.json").write_text(json.dumps(key, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"{len(items)}문항을 {out}에 만들었어요. 글을 못 가져온 쪽: {sorted(missing) or '없음'}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:])
