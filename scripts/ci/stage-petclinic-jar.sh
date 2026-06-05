#!/usr/bin/env bash

set -euo pipefail

src=$(find spring-petclinic/build/libs -maxdepth 1 -name '*.jar' | head -n 1)
if [ -z "$src" ]; then
  echo "Unable to locate Petclinic boot jar" >&2
  exit 1
fi

mkdir -p spring-petclinic/build/libs
cp "$src" spring-petclinic/build/libs/petclinic.jar
echo "path=spring-petclinic/build/libs/petclinic.jar" >> "$GITHUB_OUTPUT"
