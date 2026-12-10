#!/usr/bin/env bash
# Prepends one release section to CHANGELOG.md, in place.
#
# Usage: scripts/changelog-file.sh <version>        (subjects on stdin)
#
# The section is rendered by scripts/changelog.sh from the same `dev` range the
# version job scanned, so the committed file and the GitHub release body always
# agree: one generation, two destinations. The heading carries the version and
# the UTC date of the cut; older sections keep their order below it.
set -euo pipefail

version="${1:?usage: changelog-file.sh <version>}"
root="$(cd "$(dirname "$0")/.." && pwd)"
file="$root/CHANGELOG.md"
[ -f "$file" ] || { echo "no changelog at $file" >&2; exit 1; }

body="$(bash "$root/scripts/changelog.sh")"
today="$(date -u +%F)"
section="## [$version] - $today

$body"

tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT
awk -v section="$section" '
  /^## \[/ && !inserted { print section; print ""; inserted = 1 }
  { print }
  END { if (!inserted) print section }
' "$file" > "$tmp"
mv "$tmp" "$file"
trap - EXIT
