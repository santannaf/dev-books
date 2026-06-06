"""Extraction pipeline: Marker primary, PyMuPDF fallback (Proposal 01)."""
from pathlib import Path

from app.errors import AllExtractorsFailed


def run_with_fallback(extractors, pdf_path, out_dir, book, source):
    """Tries each extractor in order; returns the name of the first that produces document.md.

    Raises AllExtractorsFailed if every extractor fails.
    """
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    failures = []
    for extractor in extractors:
        try:
            extractor.extract(pdf_path, out_dir, book, source)
            if not (out_dir / "document.md").is_file():
                raise RuntimeError("produced no document.md")
            return extractor.name
        except Exception as error:  # noqa: BLE001 - fallback must survive any extractor failure
            failures.append(f"{extractor.name}: {error}")
    raise AllExtractorsFailed("; ".join(failures))
