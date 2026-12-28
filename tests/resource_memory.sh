#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
j=${1:?org.json jar}
compiler=${KOTLINC:-kotlinc}
bash "$compiler" -cp "$j" application/skills/localization/native/ResourceMemory.kt tests/ResourceMemoryTest.kt -include-runtime -d "$tmp/check.jar"
for step in first restart; do
  java -cp "$tmp/check.jar:$j" app.vivy.android.ResourceMemoryTestKt "$tmp/store" "$step"
done
