#!/usr/bin/env bash

set -euo pipefail

OUTPUT_FILE=${1:-gradle-state.tgz}
STATE_PATHS=(.gradle buildSrc/.gradle buildSrc/build)

paths=()
for dir in "${STATE_PATHS[@]}"; do
  if [ -d "$dir" ]; then
    paths+=("$dir")
  fi
done

if [ ${#paths[@]} -eq 0 ]; then
  if [ -n "${GITHUB_OUTPUT:-}" ]; then
    echo "present=false" >> "$GITHUB_OUTPUT"
  fi
  exit 0
fi

tar czf "$OUTPUT_FILE" "${paths[@]}"

if [ -n "${GITHUB_OUTPUT:-}" ]; then
  echo "present=true" >> "$GITHUB_OUTPUT"
fi
