"""Fallback tests for the extraction pipeline (Proposal 01).

Run: cd extraction-service && python -m unittest discover tests
"""
import tempfile
import unittest
from pathlib import Path

from app.errors import AllExtractorsFailed
from app.pipeline import run_with_fallback


class FakeExtractor:
    def __init__(self, name, fail=False):
        self.name = name
        self.fail = fail
        self.called = False

    def extract(self, pdf_path, out_dir, book, source):
        self.called = True
        if self.fail:
            raise RuntimeError("boom")
        (Path(out_dir) / "document.md").write_text("# x\n\ncontent\n", encoding="utf-8")


class FallbackTest(unittest.TestCase):
    def test_uses_marker_when_it_succeeds(self):
        with tempfile.TemporaryDirectory() as out:
            marker = FakeExtractor("marker")
            pymupdf = FakeExtractor("pymupdf")
            used = run_with_fallback([marker, pymupdf], "x.pdf", out, "x", "x.pdf")
            self.assertEqual(used, "marker")
            self.assertFalse(pymupdf.called, "fallback must not run when marker succeeds")

    def test_falls_back_to_pymupdf_when_marker_fails(self):
        with tempfile.TemporaryDirectory() as out:
            marker = FakeExtractor("marker", fail=True)
            pymupdf = FakeExtractor("pymupdf")
            used = run_with_fallback([marker, pymupdf], "x.pdf", out, "x", "x.pdf")
            self.assertEqual(used, "pymupdf")
            self.assertTrue(marker.called)

    def test_raises_when_all_extractors_fail(self):
        with tempfile.TemporaryDirectory() as out:
            marker = FakeExtractor("marker", fail=True)
            pymupdf = FakeExtractor("pymupdf", fail=True)
            with self.assertRaises(AllExtractorsFailed):
                run_with_fallback([marker, pymupdf], "x.pdf", out, "x", "x.pdf")


if __name__ == "__main__":
    unittest.main()
