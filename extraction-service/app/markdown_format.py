#!/usr/bin/env python3
"""Shared Markdown rendering for the Python extractors (Proposal 00).

Mirrors the Java MarkdownFormat so every extractor emits the exact format defined
in docs/extraction-format.md. Used by extract_pymupdf/docling/marker.
"""
from pathlib import Path


def book_title(stem):
    words = stem.replace("_", " ").replace("-", " ").split()
    title = " ".join(w[0].upper() + w[1:] for w in words)
    return title or stem


def header(book, extractor, source):
    return (
        f"# {book_title(book)}\n\n"
        f"<!-- extractor: {extractor} -->\n"
        f"<!-- source: {source} -->\n\n"
        "---\n"
    )


def render_page_file(page_number, text):
    return f"## Page {page_number}\n\n{text.strip()}\n\n"


def render_document(book, extractor, source, pages):
    out = [header(book, extractor, source)]
    for index, text in enumerate(pages, start=1):
        out.append(f"\n## Page {index}\n\n{text.strip()}\n\n---\n")
    return "".join(out)


def write_paged(out_dir, book, extractor, source, pages):
    """Page-based extractors (PDFBox/PyMuPDF style): document.md + pages/page-NNN.md."""
    out_dir = Path(out_dir)
    pages_dir = out_dir / "pages"
    pages_dir.mkdir(parents=True, exist_ok=True)
    for index, text in enumerate(pages, start=1):
        (pages_dir / f"page-{index:03d}.md").write_text(
            render_page_file(index, text), encoding="utf-8"
        )
    document = out_dir / "document.md"
    document.write_text(render_document(book, extractor, source, pages), encoding="utf-8")
    return document


def write_structural(out_dir, book, extractor, source, body_markdown):
    """Structural extractors (Docling/Marker): metadata header + native Markdown body."""
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    document = out_dir / "document.md"
    body = body_markdown.strip()
    document.write_text(header(book, extractor, source) + "\n" + body + "\n", encoding="utf-8")
    return document
