#!/usr/bin/env bash
# Prints the newest released version and the version the next release gets, as "last next".
# The next one is the last one with its third number raised, or {appVersion}.0 when appVersion
# in gradle.properties was raised above the last release.
set -euo pipefail
base=$(sed -n 's/^appVersion=//p' gradle.properties)
[[ "$base" =~ ^[0-9]+\.[0-9]+$ ]] || { echo "appVersion in gradle.properties must be like 0.84." >&2; exit 1; }
last=$(git ls-remote --tags --refs origin 'v*' | sed -n 's|.*refs/tags/v\([0-9]*\.[0-9]*\.[0-9]*\)$|\1|p' | sort -V | tail -1)
[ -n "$last" ] || { echo "No release tag found." >&2; exit 1; }
if [ "$(printf '%s\n' "$base" "${last%.*}" | sort -V | tail -1)" = "${last%.*}" ]; then
  echo "$last ${last%.*}.$((${last##*.} + 1))"
else
  echo "$last $base.0"
fi
