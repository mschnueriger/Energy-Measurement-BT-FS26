#!/usr/bin/env bash

set -euo pipefail

jpath=$(find "$PWD/build/tools" -type f -name 'joularcore' -perm -111 | head -n 1)
if [ -z "$jpath" ]; then
  echo "Failed to locate joularcore binary" >&2
  exit 1
fi

dest="$PWD/build/tools/joularcore-dist"
mkdir -p "$dest"
if [ "$jpath" != "$dest/joularcore" ]; then
  cp "$jpath" "$dest/joularcore"
else
  echo "Using cached JoularCore binary"
fi

chmod +x "$dest/joularcore"
echo "path=build/tools/joularcore-dist/joularcore" >> "$GITHUB_OUTPUT"

