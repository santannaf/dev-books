#!/usr/bin/env python3
"""Aggregate every report.json under output/ into a single comparison table (Proposal 00).

Usage: make_summary.py [--output-dir output]
Writes <output-dir>/summary.md.
"""
import argparse
import json
from pathlib import Path


def collect_reports(output_dir):
    rows = []
    for report_path in sorted(output_dir.glob("*/*/report.json")):
        try:
            data = json.loads(report_path.read_text(encoding="utf-8"))
        except (json.JSONDecodeError, OSError):
            continue
        metrics = data.get("metrics", {})
        rows.append({
            "book": data.get("book", report_path.parent.parent.name),
            "extractor": data.get("extractor", report_path.parent.name),
            "status": data.get("status", "?"),
            "pages": data.get("pagesProcessed", 0),
            "sizeKB": round(metrics.get("markdownSizeBytes", 0) / 1024, 1),
            "code": metrics.get("codeBlocksDetected", 0),
            "tables": metrics.get("tablesDetected", 0),
            "empty": metrics.get("emptyPages", 0),
            "issues": ", ".join(data.get("issues", [])) or "-",
        })
    return rows


def render_summary(rows):
    lines = [
        "# Extraction Summary",
        "",
        "Agregado automático dos `report.json`. Sinais para a avaliação manual — não substitui a rubrica.",
        "",
        "| Book | Extractor | Status | Pages | Size (KB) | Code | Tables | Empty | Issues |",
        "| --- | --- | --- | --- | --- | --- | --- | --- | --- |",
    ]
    for r in rows:
        lines.append(
            f"| {r['book']} | {r['extractor']} | {r['status']} | {r['pages']} | "
            f"{r['sizeKB']} | {r['code']} | {r['tables']} | {r['empty']} | {r['issues']} |"
        )
    if not rows:
        lines.append("| _(no report.json found — run ./scripts/run_all.sh)_ | | | | | | | | |")
    lines.append("")
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description="Aggregate report.json files into summary.md.")
    parser.add_argument("--output-dir", default="output")
    args = parser.parse_args()

    output_dir = Path(args.output_dir)
    rows = collect_reports(output_dir)
    summary = output_dir / "summary.md"
    summary.parent.mkdir(parents=True, exist_ok=True)
    summary.write_text(render_summary(rows), encoding="utf-8")
    print(str(summary))


if __name__ == "__main__":
    main()
