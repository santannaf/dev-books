"""Unit tests for make_report (Proposal 00 extraction lab).

Run: python3 -m unittest scripts/lib/test_make_report.py
"""
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_report as mr  # noqa: E402

PAGE_DOC = """# Sample

<!-- extractor: pdfbox -->
<!-- source: input/books/sample.pdf -->

---

## Page 1

Intro paragraph with some words.

```java
class A {}
```

---

## Page 2

| Col A | Col B |
| --- | --- |
| 1 | 2 |

---
"""


class MetricsTest(unittest.TestCase):
    def test_counts_code_blocks(self):
        self.assertEqual(mr.count_code_blocks(PAGE_DOC), 1)

    def test_counts_tables(self):
        self.assertEqual(mr.count_tables(PAGE_DOC), 1)

    def test_page_bodies_split(self):
        bodies = mr.page_bodies(PAGE_DOC)
        self.assertEqual(len(bodies), 2)
        self.assertIn("Intro paragraph", bodies[0])

    def test_empty_page_detected(self):
        doc = "## Page 1\n\ncontent\n\n---\n\n## Page 2\n\n\n\n---\n"
        metrics, pages, _ = mr.compute_metrics(doc, None)
        self.assertEqual(pages, 2)
        self.assertEqual(metrics["emptyPages"], 1)
        self.assertGreater(metrics["averageCharsPerPage"], 0)


class IssuesTest(unittest.TestCase):
    def test_unbalanced_fence_is_broken_code_block(self):
        doc = "## Page 1\n\n```java\nclass A {}\n"  # opening fence, never closed
        bodies = mr.page_bodies(doc)
        issues = mr.detect_issues(doc, bodies, None)
        self.assertIn("possible_broken_code_block", issues)

    def test_repeated_line_is_header_footer_noise(self):
        doc = (
            "## Page 1\n\nChapter 1 Footer\nreal content one\n\n---\n"
            "## Page 2\n\nChapter 1 Footer\nreal content two\n\n---\n"
            "## Page 3\n\nChapter 1 Footer\nreal content three\n\n---\n"
        )
        bodies = mr.page_bodies(doc)
        issues = mr.detect_issues(doc, bodies, None)
        self.assertIn("possible_header_footer_noise", issues)

    def test_missing_pages_dir_flagged(self):
        bodies = mr.page_bodies(PAGE_DOC)
        issues = mr.detect_issues(PAGE_DOC, bodies, None)
        self.assertIn("no_pages_directory", issues)

    def test_issues_is_always_a_list(self):
        clean = "## Page 1\n\njust text\n\n---\n"
        with tempfile.TemporaryDirectory() as d:
            pages = Path(d) / "pages"
            pages.mkdir()
            (pages / "page-001.md").write_text("## Page 1\n\njust text\n")
            issues = mr.detect_issues(clean, mr.page_bodies(clean), pages)
        self.assertIsInstance(issues, list)
        self.assertEqual(issues, [])


class BuildReportTest(unittest.TestCase):
    def test_success_report(self):
        with tempfile.TemporaryDirectory() as d:
            out_dir = Path(d)
            (out_dir / "document.md").write_text(PAGE_DOC)
            pages = out_dir / "pages"
            pages.mkdir()
            (pages / "page-001.md").write_text("## Page 1\n\nx\n")
            (pages / "page-002.md").write_text("## Page 2\n\ny\n")
            report = mr.build_report("sample", "pdfbox", "input/books/sample.pdf", out_dir)
        self.assertEqual(report["status"], "SUCCESS")
        self.assertEqual(report["book"], "sample")
        self.assertEqual(report["extractor"], "pdfbox")
        self.assertEqual(report["pagesProcessed"], 2)
        self.assertIsInstance(report["issues"], list)
        self.assertIn("markdownSizeBytes", report["metrics"])

    def test_error_report_when_document_missing(self):
        with tempfile.TemporaryDirectory() as d:
            out_dir = Path(d)  # no document.md written
            report = mr.build_report("sample", "docling", "input/books/sample.pdf", out_dir)
        self.assertEqual(report["status"], "ERROR")
        self.assertIsInstance(report["issues"], list)
        self.assertTrue(len(report["issues"]) >= 1)
        # schema stays stable even on failure
        self.assertIn("metrics", report)
        self.assertEqual(report["pagesProcessed"], 0)


if __name__ == "__main__":
    unittest.main()
