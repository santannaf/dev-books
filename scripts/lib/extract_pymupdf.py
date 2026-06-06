#!/usr/bin/env python3
"""PyMuPDF page-based extractor (Proposal 00).

Reads a PDF page by page, orders text blocks top-to-bottom / left-to-right to
approximate visual reading order, and writes the standardized page-based Markdown.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import md_common  # noqa: E402

try:
    import fitz  # PyMuPDF
except ImportError:
    sys.stderr.write(
        "[pymupdf] PyMuPDF not installed. Activate the venv and run: pip install pymupdf\n"
    )
    sys.exit(3)


def extract_page_text(page):
    blocks = page.get_text("blocks")
    # block tuple: (x0, y0, x1, y1, text, block_no, block_type); keep text blocks only.
    text_blocks = [b for b in blocks if len(b) >= 6 and b[4].strip()]
    text_blocks.sort(key=lambda b: (round(b[1]), round(b[0])))
    return "\n\n".join(b[4].strip() for b in text_blocks)


def main():
    parser = argparse.ArgumentParser(description="Extract a PDF to Markdown with PyMuPDF.")
    parser.add_argument("--pdf", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--book", required=True)
    parser.add_argument("--source", required=True)
    args = parser.parse_args()

    with fitz.open(args.pdf) as document:
        pages = [extract_page_text(page) for page in document]

    written = md_common.write_paged(args.out_dir, args.book, "pymupdf", args.source, pages)
    print(str(written))


if __name__ == "__main__":
    main()
