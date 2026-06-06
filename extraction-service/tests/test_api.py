"""FastAPI async API tests (Proposal 01).

Uses fake extractors injected into the app, so no ML models are loaded.
"""
import tempfile
import unittest
from pathlib import Path

from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app


class FakeExtractor:
    name = "marker"

    def extract(self, pdf_path, out_dir, book, source):
        (Path(out_dir) / "document.md").write_text("# Book\n\ntext\n", encoding="utf-8")


class ApiTest(unittest.TestCase):
    def _client(self, input_dir, shared_dir):
        settings = Settings(shared_dir=Path(shared_dir), input_dir=Path(input_dir))
        app = create_app(settings=settings, extractors=[FakeExtractor()])
        return TestClient(app)

    def test_post_returns_202_with_job_id_then_done(self):
        with tempfile.TemporaryDirectory() as inp, tempfile.TemporaryDirectory() as shared:
            (Path(inp) / "book.pdf").write_bytes(b"%PDF-1.4")
            with self._client(inp, shared) as client:
                response = client.post("/extractions", json={"pdfPath": "book.pdf"})
                self.assertEqual(response.status_code, 202)
                job_id = response.json()["jobId"]
                self.assertTrue(job_id)

                status = client.get(f"/extractions/{job_id}")
                self.assertEqual(status.status_code, 200)
                body = status.json()
                self.assertEqual(body["status"], "DONE")
                self.assertEqual(body["extractorUsed"], "marker")

    def test_get_unknown_job_returns_404(self):
        with tempfile.TemporaryDirectory() as inp, tempfile.TemporaryDirectory() as shared:
            with self._client(inp, shared) as client:
                self.assertEqual(client.get("/extractions/nope").status_code, 404)

    def test_post_invalid_path_returns_400(self):
        with tempfile.TemporaryDirectory() as inp, tempfile.TemporaryDirectory() as shared:
            with self._client(inp, shared) as client:
                response = client.post("/extractions", json={"pdfPath": "../../etc/passwd"})
                self.assertEqual(response.status_code, 400)


if __name__ == "__main__":
    unittest.main()
