#!/usr/bin/env python3
"""Shared quality-report generator for the PDF extraction lab (Proposal 00).

Every extractor script calls this AFTER producing document.md, so the metric and
issue heuristics are computed in exactly one place — keeping reports comparable
across PDFBox, PyMuPDF, Docling and Marker.

CLI:
    make_report.py --book <name> --extractor <name> --source <pdf> \\
                   --out-dir <output/{book}/{extractor}> [--status ERROR] [--error <msg>]

The functions below are pure/importable and covered by test_make_report.py.
"""
import argparse
import json
import re
from collections import Counter
from pathlib import Path

CODE_FENCE_RE = re.compile(r"(?m)^```")
PAGE_HEADER_RE = re.compile(r"(?m)^## Page \d+\s*$")
TABLE_CELL_RE = re.compile(r":?-{2,}:?")
MAX_NOISE_LINE_LEN = 60


def count_code_blocks(text):
    return len(CODE_FENCE_RE.findall(text)) // 2


def has_unbalanced_code_fence(text):
    return len(CODE_FENCE_RE.findall(text)) % 2 != 0


def _is_table_separator(line):
    stripped = line.strip()
    if "-" not in stripped:
        return False
    cells = [c.strip() for c in stripped.strip("|").split("|")]
    cells = [c for c in cells if c != ""]
    if not cells:
        return False
    return all(TABLE_CELL_RE.fullmatch(c) for c in cells)


def count_tables(text):
    lines = text.splitlines()
    count = 0
    for i in range(len(lines) - 1):
        if "|" in lines[i] and _is_table_separator(lines[i + 1]):
            count += 1
    return count


def page_bodies(text):
    matches = list(PAGE_HEADER_RE.finditer(text))
    bodies = []
    for idx, match in enumerate(matches):
        start = match.end()
        end = matches[idx + 1].start() if idx + 1 < len(matches) else len(text)
        body = text[start:end]
        body = re.sub(r"\n---\s*$", "", body).strip()
        bodies.append(body)
    return bodies


def _strip_metadata_header(text):
    if text.lstrip().startswith("#"):
        marker = text.find("\n---\n")
        if marker != -1:
            return text[marker + len("\n---\n"):]
    return text


def compute_metrics(text, pages_dir):
    bodies = page_bodies(text)
    pages_from_doc = len(bodies)
    pages_from_dir = _count_page_files(pages_dir)
    pages_processed = pages_from_doc if pages_from_doc else pages_from_dir

    if bodies:
        total_chars = sum(len(b) for b in bodies)
        empty_pages = sum(1 for b in bodies if not b.strip())
    else:
        total_chars = len(_strip_metadata_header(text))
        empty_pages = 0

    average = round(total_chars / pages_processed) if pages_processed else total_chars
    metrics = {
        "markdownSizeBytes": len(text.encode("utf-8")),
        "emptyPages": empty_pages,
        "codeBlocksDetected": count_code_blocks(text),
        "tablesDetected": count_tables(text),
        "averageCharsPerPage": average,
    }
    return metrics, pages_processed, bodies


def detect_issues(text, bodies, pages_dir):
    issues = []
    if has_unbalanced_code_fence(text):
        issues.append("possible_broken_code_block")
    if _header_footer_noise(bodies):
        issues.append("possible_header_footer_noise")
    if not _has_pages_dir(pages_dir):
        issues.append("no_pages_directory")
    return issues


def _header_footer_noise(bodies):
    if len(bodies) < 3:
        return False
    candidates = Counter()
    for body in bodies:
        lines = [line.strip() for line in body.splitlines() if line.strip()]
        if not lines:
            continue
        for candidate in {lines[0], lines[-1]}:
            if 0 < len(candidate) <= MAX_NOISE_LINE_LEN:
                candidates[candidate] += 1
    threshold = max(3, (len(bodies) + 1) // 2)
    return any(count >= threshold for count in candidates.values())


def _count_page_files(pages_dir):
    if pages_dir is None:
        return 0
    pages_dir = Path(pages_dir)
    if not pages_dir.is_dir():
        return 0
    return len(list(pages_dir.glob("page-*.md")))


def _has_pages_dir(pages_dir):
    return _count_page_files(pages_dir) > 0


def _empty_metrics():
    return {
        "markdownSizeBytes": 0,
        "emptyPages": 0,
        "codeBlocksDetected": 0,
        "tablesDetected": 0,
        "averageCharsPerPage": 0,
    }


def build_report(book, extractor, source, out_dir, status=None, error=None):
    out_dir = Path(out_dir)
    document = out_dir / "document.md"
    output_markdown = str(document)

    if status == "ERROR" or not document.is_file():
        issues = []
        if error:
            issues.append(error)
        elif not document.is_file():
            issues.append("extraction_produced_no_document")
        return {
            "book": book,
            "extractor": extractor,
            "status": "ERROR",
            "pagesProcessed": 0,
            "outputMarkdown": output_markdown,
            "issues": issues,
            "metrics": _empty_metrics(),
        }

    text = document.read_text(encoding="utf-8")
    pages_dir = out_dir / "pages"
    metrics, pages_processed, bodies = compute_metrics(text, pages_dir)
    metrics["markdownSizeBytes"] = document.stat().st_size
    issues = detect_issues(text, bodies, pages_dir)
    return {
        "book": book,
        "extractor": extractor,
        "status": "SUCCESS",
        "pagesProcessed": pages_processed,
        "outputMarkdown": output_markdown,
        "issues": issues,
        "metrics": metrics,
    }


def main():
    parser = argparse.ArgumentParser(description="Generate report.json for an extractor run.")
    parser.add_argument("--book", required=True)
    parser.add_argument("--extractor", required=True)
    parser.add_argument("--source", required=True)
    parser.add_argument("--out-dir", required=True, help="Directory holding document.md")
    parser.add_argument("--status", choices=["SUCCESS", "ERROR"], default=None)
    parser.add_argument("--error", default=None, help="Failure reason recorded in issues")
    args = parser.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    report = build_report(args.book, args.extractor, args.source, out_dir, args.status, args.error)

    report_path = out_dir / "report.json"
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(str(report_path))


if __name__ == "__main__":
    main()
