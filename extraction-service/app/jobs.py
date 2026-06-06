"""Job state and atomic status.json writing (Proposal 01).

Job state is kept in memory this phase (swappable for a DB later). status.json on disk is
the completion signal read by the Java side — see docs/file-drop-contract.md.
"""
import json
import os
import tempfile
import threading
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional

STATUS_RUNNING = "RUNNING"
STATUS_DONE = "DONE"
STATUS_FAILED = "FAILED"


def _now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


@dataclass
class JobState:
    job_id: str
    book: str
    pdf_path: str
    status: str = STATUS_RUNNING
    extractor_used: Optional[str] = None
    error: Optional[str] = None
    markdown_path: Optional[str] = None

    def to_status_payload(self) -> dict:
        return {
            "jobId": self.job_id,
            "book": self.book,
            "status": self.status,
            "extractorUsed": self.extractor_used,
            "pdfPath": self.pdf_path,
            "error": self.error,
            "markdownPath": self.markdown_path,
            "updatedAt": _now_iso(),
        }


def write_status_atomic(out_dir, payload: dict) -> Path:
    """Writes status.json atomically (temp file in the same dir + os.replace)."""
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    target = out_dir / "status.json"
    fd, tmp = tempfile.mkstemp(dir=str(out_dir), prefix=".status-", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as handle:
            json.dump(payload, handle, indent=2, ensure_ascii=False)
        os.replace(tmp, target)
    finally:
        if os.path.exists(tmp):
            os.remove(tmp)
    return target


class JobRegistry:
    """Thread-safe in-memory job store."""

    def __init__(self):
        self._jobs: dict[str, JobState] = {}
        self._lock = threading.Lock()

    def put(self, job: JobState) -> None:
        with self._lock:
            self._jobs[job.job_id] = job

    def get(self, job_id: str) -> Optional[JobState]:
        with self._lock:
            return self._jobs.get(job_id)
