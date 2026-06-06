#!/usr/bin/env bash
# Extractor: PyMuPDF (page-based) -> Markdown. Then generate report.json.
# Usage: ./scripts/extract_pymupdf.sh <path-to-pdf>
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/lib/common.sh"

pdf="${1:-}"
require_pdf_arg "$pdf"
pdf_abs="$(abs_path "$pdf")"
book="$(book_name_from_pdf "$pdf")"
out_dir="$(out_dir_for "$book" pymupdf)"

status=SUCCESS
error=""
if ! python3 "$SCRIPT_DIR/lib/extract_pymupdf.py" \
        --pdf "$pdf_abs" --out-dir "$out_dir" --book "$book" --source "$pdf"; then
    status=ERROR
    error="pymupdf_extraction_failed"
fi

make_report "$book" pymupdf "$pdf" "$out_dir" "$status" "$error"
[ "$status" = "ERROR" ] && exit 1 || exit 0
