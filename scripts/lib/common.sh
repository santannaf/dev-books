#!/usr/bin/env bash
# Shared helpers for the extraction lab scripts (Proposal 00).
# Sourced by scripts/extract_*.sh and scripts/run_all.sh.

LIB_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$LIB_DIR/../.." && pwd)"

# Validate the PDF argument: present and an existing file. Exit non-zero otherwise.
require_pdf_arg() {
    local pdf="${1:-}"
    if [ -z "$pdf" ]; then
        echo "Error: missing PDF path. Usage: $0 <path-to-pdf>" >&2
        exit 1
    fi
    if [ ! -f "$pdf" ]; then
        echo "Error: PDF not found: $pdf" >&2
        exit 1
    fi
}

# Book name = PDF file name without the .pdf/.PDF extension.
book_name_from_pdf() {
    local base
    base="$(basename "$1")"
    printf '%s' "${base%.[Pp][Dd][Ff]}"
}

# Absolute path of a file (so scripts work regardless of current directory).
abs_path() {
    printf '%s' "$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
}

# output/{book}/{extractor}
out_dir_for() {
    printf '%s' "$REPO_ROOT/output/$1/$2"
}

# Generate report.json. Args: book extractor source out_dir [status] [error]
make_report() {
    local book="$1" extractor="$2" source="$3" out_dir="$4" status="${5:-}" error="${6:-}"
    if [ "$status" = "ERROR" ]; then
        python3 "$LIB_DIR/make_report.py" \
            --book "$book" --extractor "$extractor" --source "$source" \
            --out-dir "$out_dir" --status ERROR --error "${error:-extraction_failed}"
    else
        python3 "$LIB_DIR/make_report.py" \
            --book "$book" --extractor "$extractor" --source "$source" \
            --out-dir "$out_dir"
    fi
}
