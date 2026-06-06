"""Service orchestration tests: status.json transitions and path validation (Proposal 01)."""
import json
import tempfile
import unittest
from pathlib import Path

from app.config import validate_pdf_path
from app.errors import InvalidPdfPath
from app.jobs import STATUS_DONE, STATUS_FAILED, JobRegistry, JobState
from app.service import process_extraction


class FakeExtractor:
    def __init__(self, name, fail=False):
        self.name = name
        self.fail = fail

    def extract(self, pdf_path, out_dir, book, source):
        if self.fail:
            raise RuntimeError("boom")
        (Path(out_dir) / "document.md").write_text(
            "# Book\n\n<!-- extractor: x -->\n\n---\n\n## Page 1\n\ntext\n\n---\n",
            encoding="utf-8",
        )


class ProcessExtractionTest(unittest.TestCase):
    def test_success_writes_done_status_and_report(self):
        with tempfile.TemporaryDirectory() as shared:
            registry = JobRegistry()
            job = JobState(job_id="j1", book="book", pdf_path="book.pdf")
            result = process_extraction(job, [FakeExtractor("marker")], shared, registry)

            self.assertEqual(result.status, STATUS_DONE)
            self.assertEqual(result.extractor_used, "marker")
            out = Path(shared) / "book"
            self.assertTrue((out / "document.md").is_file())
            self.assertTrue((out / "report.json").is_file())
            status = json.loads((out / "status.json").read_text())
            self.assertEqual(status["status"], "DONE")
            self.assertEqual(status["extractorUsed"], "marker")
            self.assertEqual(registry.get("j1").status, STATUS_DONE)

    def test_all_failing_writes_failed_status(self):
        with tempfile.TemporaryDirectory() as shared:
            registry = JobRegistry()
            job = JobState(job_id="j2", book="book", pdf_path="book.pdf")
            result = process_extraction(
                job, [FakeExtractor("marker", fail=True), FakeExtractor("pymupdf", fail=True)], shared, registry
            )
            self.assertEqual(result.status, STATUS_FAILED)
            status = json.loads((Path(shared) / "book" / "status.json").read_text())
            self.assertEqual(status["status"], "FAILED")
            self.assertIsNotNone(status["error"])
            self.assertFalse((Path(shared) / "book" / "document.md").is_file())


class PathValidationTest(unittest.TestCase):
    def test_rejects_traversal(self):
        with tempfile.TemporaryDirectory() as base:
            with self.assertRaises(InvalidPdfPath):
                validate_pdf_path("../../etc/passwd", base)

    def test_rejects_missing_file(self):
        with tempfile.TemporaryDirectory() as base:
            with self.assertRaises(InvalidPdfPath):
                validate_pdf_path("nope.pdf", base)

    def test_accepts_file_under_input_dir(self):
        with tempfile.TemporaryDirectory() as base:
            pdf = Path(base) / "book.pdf"
            pdf.write_bytes(b"%PDF-1.4")
            resolved = validate_pdf_path("book.pdf", base)
            self.assertEqual(resolved, pdf.resolve())


if __name__ == "__main__":
    unittest.main()
