"""Service settings and PDF path validation (Proposal 01)."""
import os
from dataclasses import dataclass
from pathlib import Path

from app.errors import InvalidPdfPath

_REPO_ROOT = Path(__file__).resolve().parents[2]


@dataclass(frozen=True)
class Settings:
    shared_dir: Path
    input_dir: Path

    @staticmethod
    def from_env() -> "Settings":
        shared = Path(os.environ.get("DEVBOOKS_SHARED_DIR", _REPO_ROOT / "shared" / "markdown"))
        input_dir = Path(os.environ.get("DEVBOOKS_INPUT_DIR", _REPO_ROOT / "input" / "books"))
        return Settings(shared_dir=shared.resolve(), input_dir=input_dir.resolve())


def validate_pdf_path(pdf_path: str, input_dir) -> Path:
    """Resolves pdf_path and ensures it is an existing file under input_dir.

    Rejects directory traversal — the resolved path must live inside input_dir.
    """
    base = Path(input_dir).resolve()
    candidate = Path(pdf_path)
    if not candidate.is_absolute():
        candidate = base / candidate
    candidate = candidate.resolve()

    if candidate != base and base not in candidate.parents:
        raise InvalidPdfPath(f"path outside allowed input dir: {pdf_path}")
    if not candidate.is_file():
        raise InvalidPdfPath(f"PDF not found: {pdf_path}")
    return candidate
