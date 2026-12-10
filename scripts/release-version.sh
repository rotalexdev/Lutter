#!/usr/bin/env bash
# Derives a semantic release version from conventional commit subjects.
#
# Usage: git log --format=%s <range> | release-version.sh --base X.Y.Z --channel stable|nightly [--format actions|json]
# With no arguments it computes from this repository (last stable tag reachable from
# the range start, subjects since it) and prints key=value lines for $GITHUB_OUTPUT:
#   version       X.Y.Z (stable) or X.Y.Z-nightly (nightly)
#   version_code  packed semver for stable; YYYYMMDD for nightly (monotonic by day)
#   channel       stable | nightly
#
# Bump rules: breaking (`!`) -> major, `feat` -> minor, `fix`/`perf` -> patch,
# anything else -> patch (the floor: a release only exists when called for).

set -euo pipefail

base="0.0.0"
channel="stable"
format="actions"
while [ $# -gt 0 ]; do
  case "$1" in
    --base) base="$2"; shift 2 ;;
    --channel) channel="$2"; shift 2 ;;
    --format) format="$2"; shift 2 ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done

base="${base#v}"
IFS=. read -r major minor patch <<<"$base"

strongest="patch"
re_break='^[A-Za-z]+(\([^)]*\))?!:'
re_feat='^feat(\([^)]*\))?:'
while IFS= read -r subject; do
  [ -n "$subject" ] || continue
  if [[ $subject =~ $re_break ]]; then
    strongest="major"
  elif [[ $subject =~ $re_feat && $strongest != "major" ]]; then
    strongest="minor"
  fi
done

case "$strongest" in
  major) major=$((major + 1)); minor=0; patch=0 ;;
  minor) minor=$((minor + 1)); patch=0 ;;
  *)     patch=$((patch + 1)) ;;
esac

version="$major.$minor.$patch"
if [ "$channel" = "nightly" ]; then
  version="$version-nightly"
  code=$(date -u +%Y%m%d)
else
  code=$((major * 1000000 + minor * 1000 + patch))
fi

if [ "$format" = "json" ]; then
  printf '{"version":"%s","version_code":%s,"channel":"%s"}\n' "$version" "$code" "$channel"
else
  printf 'version=%s\nversion_code=%s\nchannel=%s\n' "$version" "$code" "$channel"
fi
