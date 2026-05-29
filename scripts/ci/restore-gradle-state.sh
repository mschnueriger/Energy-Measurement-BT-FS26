#!/usr/bin/env bash

set -euo pipefail

ARCHIVE=${1:-gradle-state.tgz}

if [ ! -f "$ARCHIVE" ]; then
  echo "Archive $ARCHIVE not found" >&2
  exit 1
fi

tar xzf "$ARCHIVE"
rm -f "$ARCHIVE"
