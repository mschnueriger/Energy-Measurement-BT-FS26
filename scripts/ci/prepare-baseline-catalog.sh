#!/usr/bin/env bash

set -euo pipefail

mkdir -p build/baseline
candidate=$(find baseline-data -type f -name 'catalog.json' | head -n 1)
if [ -z "$candidate" ]; then
  echo "No baseline catalog.json found in downloaded baseline artifact. Skipping baseline comparison." >&2
  exit 0
fi

cp "$candidate" build/baseline/catalog.json

