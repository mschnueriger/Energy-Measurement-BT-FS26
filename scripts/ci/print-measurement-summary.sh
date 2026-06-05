#!/usr/bin/env bash

set -euo pipefail

if [ -f pr-comment.md ]; then
  cat pr-comment.md
else
  echo "No measurement summary generated."
fi

