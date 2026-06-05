#!/usr/bin/env bash

set -euo pipefail

count=$(find build/measurements -type f -name 'metadata.json' | wc -l | tr -d ' ')
if [ "$count" -eq 0 ]; then
  echo "No measurement metadata.json files were produced under build/measurements." >&2
  exit 1
fi

echo "Verified $count measurement metadata files."
