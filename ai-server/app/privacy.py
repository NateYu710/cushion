"""AI API로 보내기 전에 전화번호와 주민등록번호를 가린다."""

import re

_SEPARATOR = r"[-.\s–—]*"
_RESIDENT_NUMBER = re.compile(rf"(?<!\d)\d{{6}}{_SEPARATOR}[1-8]\d{{6}}(?!\d)")
_PHONE_NUMBER = re.compile(
    rf"(?<!\d)(?:\+?82{_SEPARATOR}\(?0?|\(?0)\d{{1,2}}\)?{_SEPARATOR}\d{{3,4}}{_SEPARATOR}\d{{4}}(?!\d)"
)


def mask(text: str) -> str:
    text = _RESIDENT_NUMBER.sub("[주민등록번호]", text)
    return _PHONE_NUMBER.sub("[전화번호]", text)
