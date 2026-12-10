#!/usr/bin/env bash
# Renders a release changelog from conventional-commit subjects on stdin.
#
# Usage: git log --format=%s <range> | scripts/changelog.sh
#
# Nightly releases get no changelog (the rolling body names the commit only); this
# feeds the stable release body. Subjects are the squash titles that landed on `dev`,
# which is exactly the range the version job already scans — so the changelog and the
# bump always describe the same commits. Breaking changes are listed first, then
# features, then fixes; everything else (docs, chore, ci, ...) is grouped last so a
# release body stays scannable.
set -euo pipefail

breaking="" features="" fixes="" other=""
while IFS= read -r subject; do
  [ -n "$subject" ] || continue
  kind=$(printf '%s' "$subject" | sed -n 's/^\([A-Za-z][A-Za-z0-9_-]*\)(\([^)]*\))*\(!\)\?:.*/\1/p')
  bang=${subject##*!:}
  if [ "$bang" != "$subject" ]; then
    # contains `!:` or `!(...):` shape -> breaking
    case "$subject" in
      *'!:'*|*'!('*'):'*) breaking="${breaking}- ${subject}"$'\n' ; continue ;;
    esac
  fi
  case "$kind" in
    feat)    features="${features}- ${subject}"$'\n' ;;
    fix|perf) fixes="${fixes}- ${subject}"$'\n' ;;
    *) other="${other}- ${subject}"$'\n' ;;
  esac
done

section() {
  local title="$1" body="$2"
  if [ -n "$body" ]; then
    printf '### %s\n\n%s\n' "$title" "$body"
  fi
}

section "Breaking changes" "$breaking"
section "Features" "$features"
section "Fixes" "$fixes"
section "Other" "$other"
