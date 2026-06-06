#!/usr/bin/env bash
# Run every extractor over every PDF in input/books/.
# A failing extractor is logged and recorded in its report.json, but never aborts the batch.
# Usage: ./scripts/run_all.sh
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/lib/common.sh"

shopt -s nullglob
pdfs=("$REPO_ROOT"/input/books/*.pdf "$REPO_ROOT"/input/books/*.PDF)

if [ "${#pdfs[@]}" -eq 0 ]; then
    echo "No PDFs found in input/books/. Drop your PDFs there and re-run." >&2
    exit 1
fi

extractors=(marker pymupdf)
failures=0

for pdf in "${pdfs[@]}"; do
    echo "=== Book: $(basename "$pdf") ==="
    for extractor in "${extractors[@]}"; do
        echo ">>> $extractor"
        if ! "$SCRIPT_DIR/extract_${extractor}.sh" "$pdf"; then
            echo "!!! $extractor failed on $(basename "$pdf") (continuing)" >&2
            failures=$((failures + 1))
        fi
    done
done

echo "Done. ${#pdfs[@]} book(s) x ${#extractors[@]} extractor(s). Failures: $failures."
echo "Compare results under output/{book}/{extractor}/ and record the winner in output/extraction-decision.md."
