"""wiki/의 문서를 읽어 답변용과 폭언 판정용으로 나눠 둔다."""

from dataclasses import dataclass
from pathlib import Path

# 프롬프트에 넣는 순서다. 순서가 바뀌면 AI API의 프롬프트 캐시를 쓰지 못한다.
ANSWER_FILES = ("rules.md",)
POLICY_FILES = (
    "plans.md",
    "commitment.md",
    "billing.md",
    "roaming-addons.md",
    "loss-suspension-transfer.md",
    "dispute-cases.md",
)
ABUSE_FILES = ("criteria.md", "examples.md", "exceptions.md")


class WikiError(Exception):
    """위키 문서를 읽을 수 없다."""


@dataclass(frozen=True)
class Document:
    title: str
    content: str


@dataclass(frozen=True)
class Wiki:
    answer: tuple[Document, ...]
    policy: tuple[Document, ...]
    abuse: tuple[Document, ...]

    @property
    def document_count(self) -> int:
        return len(self.answer) + len(self.policy) + len(self.abuse)

    @property
    def policy_titles(self) -> tuple[str, ...]:
        """답변의 sourceDoc에 쓸 수 있는 제목."""
        return tuple(document.title for document in self.policy)

    @property
    def answer_text(self) -> str:
        """답변 프롬프트에 넣을 글. 폭언 판정 문서는 들어가지 않는다."""
        return _join(self.answer + self.policy)

    @property
    def abuse_text(self) -> str:
        """폭언 판정 프롬프트에 넣을 글. 답변 규칙과 정책 문서는 들어가지 않는다."""
        return _join(self.abuse)


def load_wiki(wiki_dir: Path) -> Wiki:
    return Wiki(
        answer=_load_folder(wiki_dir / "answer", ANSWER_FILES),
        policy=_load_folder(wiki_dir / "policy", POLICY_FILES),
        abuse=_load_folder(wiki_dir / "abuse", ABUSE_FILES),
    )


def _load_folder(folder: Path, names: tuple[str, ...]) -> tuple[Document, ...]:
    if not folder.is_dir():
        raise WikiError(f"위키 폴더가 없습니다: {folder}")
    # 새 문서를 넣고 목록에 적지 않으면 AI가 읽지 못한 채로 지나가므로 멈춘다.
    unlisted = sorted({path.name for path in folder.glob("*.md")} - set(names))
    if unlisted:
        raise WikiError(
            f"app/wiki.py의 목록에 없는 문서가 있습니다: {folder} ({', '.join(unlisted)})"
        )
    return tuple(_load_document(folder / name) for name in names)


def _load_document(path: Path) -> Document:
    try:
        content = path.read_text(encoding="utf-8-sig").strip()
    except FileNotFoundError:
        raise WikiError(f"위키 문서가 없습니다: {path}") from None
    except (OSError, UnicodeDecodeError) as error:
        raise WikiError(f"위키 문서를 읽지 못했습니다: {path} ({type(error).__name__})") from None
    if not content:
        raise WikiError(f"위키 문서가 비어 있습니다: {path}")
    first_line = content.splitlines()[0]
    title = first_line.removeprefix("# ").strip()
    if not first_line.startswith("# ") or not title:
        raise WikiError(f"위키 문서의 첫 줄이 '# 제목'이 아닙니다: {path}")
    return Document(title=title, content=content)


def _join(documents: tuple[Document, ...]) -> str:
    return "\n\n".join(document.content for document in documents)
