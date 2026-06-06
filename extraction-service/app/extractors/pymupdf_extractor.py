"""PyMuPDF page-based extractor (Proposal 01) — fast, no ML, fallback."""
from pathlib import Path

import fitz  # PyMuPDF

from app import markdown_format


class PyMuPdfExtractor:
    name = "pymupdf"

    def extract(self, pdf_path: str, out_dir: Path, book: str, source: str) -> None:
        with fitz.open(pdf_path) as document:
            pages = [self._page_text(page) for page in document]
        markdown_format.write_paged(out_dir, book, self.name, source, pages)

    @staticmethod
    def _page_text(page) -> str:
        blocks = page.get_text("blocks")
        text_blocks = [b for b in blocks if len(b) >= 6 and b[4].strip()]
        text_blocks.sort(key=lambda b: (round(b[1]), round(b[0])))
        return "\n\n".join(b[4].strip() for b in text_blocks)
