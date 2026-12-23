#!/bin/sh
# Prints the version of the next release: the one in gradle.properties when it is ahead of every
# release so far, otherwise the latest release with its last number increased.
# Reads the existing tags (v1.2.3, one per line) from standard input.
set -eu

planned=$(sed -n 's/^cimaise\.version=//p' "$(dirname "$0")/../gradle.properties")
latest=$(grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | sed 's/^v//' | sort -t. -k1,1n -k2,2n -k3,3n | tail -n 1 || true)

if [ -z "$latest" ]; then
    echo "$planned"
    exit
fi

next="${latest%.*}.$((${latest##*.} + 1))"
printf '%s\n%s\n' "$planned" "$next" | sort -t. -k1,1n -k2,2n -k3,3n | tail -n 1
