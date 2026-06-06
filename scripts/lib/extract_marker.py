#!/usr/bin/env python3
"""Marker structural extractor (Proposal 00).

Drives the `marker_single` CLI (more stable across releases than Marker's Python
API), reads the produced Markdown and wraps it with the mandatory metadata header.
Page provenance is not emitted as pages/, so make_report records `no_pages_directory`.
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import md_common  # noqa: E402


def run_marker(pdf, work_dir):
    subprocess.run(
        ["marker_single", pdf, "--output_dir", work_dir],
        check=True,
    )
    produced = sorted(Path(work_dir).rglob("*.md"))
    if not produced:
        raise FileNotFoundError("marker_single produced no .md output")
    return produced[0].read_text(encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description="Extract a PDF to Markdown with Marker.")
    parser.add_argument("--pdf", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--book", required=True)
    parser.add_argument("--source", required=True)
    args = parser.parse_args()

    if shutil.which("marker_single") is None:
        sys.stderr.write(
            "[marker] marker_single not found. Activate the venv and run: pip install marker-pdf\n"
        )
        sys.exit(3)

    with tempfile.TemporaryDirectory() as work_dir:
        markdown = run_marker(args.pdf, work_dir)

    written = md_common.write_structural(args.out_dir, args.book, "marker", args.source, markdown)
    print(str(written))


if __name__ == "__main__":
    main()
