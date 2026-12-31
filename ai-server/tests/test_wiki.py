import shutil

import pytest

from app.wiki import WikiError, load_wiki
from conftest import WIKI_DIR


@pytest.fixture
def wiki_copy(tmp_path):
    return shutil.copytree(WIKI_DIR, tmp_path / "wiki")


def test_실제_위키를_정해진_순서로_읽는다():
    wiki = load_wiki(WIKI_DIR)

    assert wiki.document_count == 10
    assert wiki.policy_titles == (
        "요금제 안내",
        "약정과 위약금",
        "청구와 환불",
        "로밍과 부가서비스",
        "분실·정지·명의변경",
        "분쟁 사례",
    )
    assert load_wiki(WIKI_DIR).answer_text == wiki.answer_text


def test_답변용과_판정용_문서가_섞이지_않는다():
    wiki = load_wiki(WIKI_DIR)

    for document in wiki.answer + wiki.policy:
        assert document.content in wiki.answer_text
        assert document.content not in wiki.abuse_text
    for document in wiki.abuse:
        assert document.content in wiki.abuse_text
        assert document.content not in wiki.answer_text


def test_폴더가_없으면_멈춘다(tmp_path):
    with pytest.raises(WikiError, match="폴더가 없습니다"):
        load_wiki(tmp_path)


def test_문서가_없으면_파일_이름을_알려준다(wiki_copy):
    (wiki_copy / "policy" / "billing.md").unlink()
    with pytest.raises(WikiError, match="문서가 없습니다.*billing.md"):
        load_wiki(wiki_copy)


@pytest.mark.parametrize("content", ["", " \n\n"])
def test_문서가_비어_있으면_멈춘다(wiki_copy, content):
    (wiki_copy / "abuse" / "criteria.md").write_text(content, encoding="utf-8")
    with pytest.raises(WikiError, match="비어 있습니다.*criteria.md"):
        load_wiki(wiki_copy)


def test_제목이_없으면_멈춘다(wiki_copy):
    (wiki_copy / "policy" / "plans.md").write_text("제목 없는 글", encoding="utf-8")
    with pytest.raises(WikiError, match="첫 줄.*plans.md"):
        load_wiki(wiki_copy)


def test_목록에_없는_문서가_있으면_멈춘다(wiki_copy):
    (wiki_copy / "policy" / "new.md").write_text("# 새 문서", encoding="utf-8")
    with pytest.raises(WikiError, match="new.md"):
        load_wiki(wiki_copy)
