from collections import Counter

import pytest

from app.reply import build_prompt
from eval import data
from eval.data import load_faqs, load_goldset, to_request


def test_FAQ_20개를_번호_순서로_읽는다():
    faqs = [faq for faq, _ in load_faqs()]
    assert [faq.faqId for faq in faqs] == list(range(1, 21))
    assert set(Counter(faq.category for faq in faqs).values()) == {4}


def test_AI에게_질문과_앞_대화만_보낸다():
    item = {
        "question": "질문글",
        "history": [{"sender": "CUSTOMER", "content": "앞말"}],
        "gold": "정답글",
        "solution": "풀이글",
    }
    prompt = build_prompt(to_request(item, [faq for faq, _ in load_faqs()]))
    assert "질문글" in prompt and "앞말" in prompt
    assert "정답글" not in prompt and "풀이글" not in prompt


def test_골드셋이_없으면_알려주고_멈춘다(monkeypatch, tmp_path):
    monkeypatch.setattr(data, "GOLDSET_FILE", tmp_path / "goldset.json")
    with pytest.raises(SystemExit, match="골드셋이 없습니다"):
        load_goldset()
