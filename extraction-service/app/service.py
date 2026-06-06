"""Job orchestration: run extraction, write artifacts, signal completion (Proposal 01).

Order matters (docs/file-drop-contract.md): write document.md + report.json first, then
flip status.json to DONE.
"""
import json
from pathlib import Path

from app import report
from app.errors import AllExtractorsFailed
from app.jobs import (
    STATUS_DONE,
    STATUS_FAILED,
    STATUS_RUNNING,
    JobRegistry,
    JobState,
    write_status_atomic,
)
from app.pipeline import run_with_fallback


def book_name_from_pdf(pdf_path) -> str:
    name = Path(pdf_path).name
    if name.lower().endswith(".pdf"):
        name = name[:-4]
    return name


def _persist(job: JobState, out_dir: Path, registry: JobRegistry) -> None:
    registry.put(job)
    write_status_atomic(out_dir, job.to_status_payload())


def process_extraction(job: JobState, extractors, shared_dir, registry: JobRegistry) -> JobState:
    """Runs the fallback chain for one job and keeps status.json + registry in sync."""
    out_dir = Path(shared_dir) / job.book
    out_dir.mkdir(parents=True, exist_ok=True)

    job.status = STATUS_RUNNING
    _persist(job, out_dir, registry)

    try:
        used = run_with_fallback(extractors, job.pdf_path, out_dir, job.book, job.pdf_path)
        rep = report.build_report(job.book, used, job.pdf_path, out_dir)
        (out_dir / "report.json").write_text(
            json.dumps(rep, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
        )
        job.extractor_used = used
        job.markdown_path = str(out_dir / "document.md")
        job.status = STATUS_DONE
    except AllExtractorsFailed as error:
        job.status = STATUS_FAILED
        job.error = str(error)

    _persist(job, out_dir, registry)
    return job
