#!/usr/bin/env bash

set -euo pipefail

mkdir -p build/measurements
shopt -s nullglob
for dir in artifacts/*; do
  if [ -d "$dir/build/measurements" ]; then
    rsync -a "$dir/build/measurements/" build/measurements/
  fi
done

