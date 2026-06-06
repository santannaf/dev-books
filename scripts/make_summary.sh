#!/usr/bin/env bash
# Aggregate all report.json under output/ into output/summary.md.
# Usage: ./scripts/make_summary.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/lib/common.sh"

python3 "$SCRIPT_DIR/lib/make_summary.py" --output-dir "$REPO_ROOT/output"
