"""Common extractor interface (Proposal 01).

An extractor reads a PDF and writes the standardized document.md (and pages/ when it
is page-based) into out_dir, following docs/extraction-format.md.
"""
from pathlib import Path
from typing import Protocol, runtime_checkable


@runtime_checkable
class Extractor(Protocol):
    name: str

    def extract(self, pdf_path: str, out_dir: Path, book: str, source: str) -> None:
        ...
