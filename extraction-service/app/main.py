"""FastAPI async extraction service (Proposal 01).

POST /extractions  -> 202 + jobId (background extraction)
GET  /extractions/{jobId} -> job status (RUNNING/DONE/FAILED)

Marker models are loaded once at startup (lifespan); GPU work is serialized to one job
at a time. Fake extractors can be injected via create_app(extractors=...) for tests.
"""
import threading
from contextlib import asynccontextmanager
from uuid import uuid4

from fastapi import BackgroundTasks, FastAPI, HTTPException
from pydantic import BaseModel

from app.config import Settings, validate_pdf_path
from app.errors import InvalidPdfPath
from app.jobs import JobRegistry, JobState
from app.service import book_name_from_pdf, process_extraction


class ExtractionRequest(BaseModel):
    pdfPath: str


@asynccontextmanager
async def lifespan(app: FastAPI):
    if app.state.extractors is None:
        from app.extractors.marker_extractor import MarkerExtractor, build_converter
        from app.extractors.pymupdf_extractor import PyMuPdfExtractor

        # Marker primary (warm models), PyMuPDF fallback.
        app.state.extractors = [MarkerExtractor(build_converter()), PyMuPdfExtractor()]
    yield


def _run_job(app: FastAPI, job: JobState) -> None:
    # Serialize GPU work: one extraction at a time.
    with app.state.gpu_semaphore:
        process_extraction(job, app.state.extractors, app.state.settings.shared_dir, app.state.registry)


def create_app(settings: Settings = None, extractors=None) -> FastAPI:
    settings = settings or Settings.from_env()
    app = FastAPI(title="DevBooks Extraction Service", lifespan=lifespan)
    app.state.settings = settings
    app.state.registry = JobRegistry()
    app.state.extractors = extractors
    app.state.gpu_semaphore = threading.Semaphore(1)

    @app.post("/extractions", status_code=202)
    def create_extraction(request: ExtractionRequest, background: BackgroundTasks):
        try:
            resolved = validate_pdf_path(request.pdfPath, settings.input_dir)
        except InvalidPdfPath as error:
            raise HTTPException(status_code=400, detail=str(error))

        job = JobState(job_id=uuid4().hex, book=book_name_from_pdf(resolved), pdf_path=str(resolved))
        app.state.registry.put(job)
        background.add_task(_run_job, app, job)
        return {"jobId": job.job_id, "book": job.book, "status": job.status}

    @app.get("/extractions/{job_id}")
    def get_extraction(job_id: str):
        job = app.state.registry.get(job_id)
        if job is None:
            raise HTTPException(status_code=404, detail="job not found")
        return job.to_status_payload()

    @app.get("/health")
    def health():
        return {"status": "ok"}

    return app


app = create_app()
