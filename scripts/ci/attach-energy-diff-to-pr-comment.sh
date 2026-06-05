#!/usr/bin/env bash

set -euo pipefail

if [ -f build/dashboard/data/energy-diff.md ]; then
  printf '\n\n%s\n' "$(cat build/dashboard/data/energy-diff.md)" >> pr-comment.md
fi

