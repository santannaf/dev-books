"""Marker structural extractor (Proposal 01) — primary, GPU/CUDA, warm models.

The converter loads the Marker/surya models once and is reused across jobs. Build it at
service startup (lifespan) and inject it here; left lazy only for tests/standalone use.
"""
from pathlib import Path

from app import markdown_format


def build_converter():
    """Loads the Marker models (heavy — do this once at startup)."""
    from marker.converters.pdf import PdfConverter
    from marker.models import create_model_dict

    return PdfConverter(artifact_dict=create_model_dict())


class MarkerExtractor:
    name = "marker"

    def __init__(self, converter=None):
        self._converter = converter

    @property
    def converter(self):
        if self._converter is None:
            self._converter = build_converter()
        return self._converter

    def extract(self, pdf_path: str, out_dir: Path, book: str, source: str) -> None:
        from marker.output import text_from_rendered

        rendered = self.converter(str(pdf_path))
        markdown, _, _ = text_from_rendered(rendered)
        markdown_format.write_structural(out_dir, book, self.name, source, markdown)
