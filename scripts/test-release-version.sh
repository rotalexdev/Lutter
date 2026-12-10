#!/usr/bin/env bash
# Bump rules for release-version.sh, on synthetic subjects (no git, no clock).
set -u

source "$(dirname "$0")/release-version.sh"

checks=0
failures=0
assert_eq() {
  checks=$((checks + 1))
  if [[ "$2" != "$1" ]]; then
    echo "FAIL: $3 (want [$1], got [$2])"
    failures=$((failures + 1))
  fi
}

field() { # field <key> <compute_versions output...>
  local key="$1"; shift
  printf '%s\n' "$@" | sed -n "s/^$key=//p" | head -1
}

# classify_subject
assert_eq feat "$(classify_subject 'feat(ci): promote gates')" "scoped feat"
assert_eq feat "$(classify_subject 'feat: add editor')" "bare feat"
assert_eq fix "$(classify_subject 'fix(analysis): off by one')" "scoped fix"
assert_eq fix "$(classify_subject 'perf(codegen): stream printer')" "perf is a patch"
assert_eq none "$(classify_subject 'docs: wording')" "docs does not bump"
assert_eq none "$(classify_subject 'Merge pull request #301 from dev')" "merge subject ignored"
assert_eq breaking "$(classify_subject 'feat!: drop v1 format')" "bang breaks"
assert_eq breaking "$(classify_subject 'fix(api)!: rename field')" "scoped bang breaks"

# strongest_kind over a subject list
assert_eq breaking "$(printf '%s\n' 'fix: a' 'feat!: b' 'docs: c' | strongest_kind)" "strongest wins"
assert_eq none "$(printf '%s\n' 'docs: a' 'chore: b' | strongest_kind)" "all quiet"

# compute_versions: no tag yet bumps from 0.0.0 over the whole history's strongest kind
out=$(compute_versions "" 625 625 feat)
assert_eq "0.1.0" "$(field stable_version "$out")" "first publish is 0.1.0"
assert_eq "true" "$(field publish_stable "$out")" "first publish is stable"
assert_eq "" "$(field last_tag "$out")" "no tag yet"

# breaking in 0.x bumps minor (semver section 4); at/after 1.x it bumps major
out=$(compute_versions "0.1.0" 700 12 breaking)
assert_eq "0.2.0" "$(field stable_version "$out")" "breaking in 0.x"
assert_eq "major" "$(field bump "$out")" "breaking reports major"
out=$(compute_versions "1.2.3" 700 12 breaking)
assert_eq "2.0.0" "$(field stable_version "$out")" "breaking after 1.x"

# feat -> minor, fix(+docs) -> patch
assert_eq "1.3.0" "$(field stable_version "$(compute_versions "1.2.3" 1 1 feat)")" "feat bumps minor"
assert_eq "1.2.4" "$(field stable_version "$(compute_versions "1.2.3" 1 1 fix)")" "fix bumps patch"

# no bump: nightly alpha over the last stable, counted since the tag
out=$(compute_versions "0.1.0" 640 3 none)
assert_eq "" "$(field stable_version "$out")" "no bump, no stable"
assert_eq "false" "$(field publish_stable "$out")" "no bump publishes nightly"
assert_eq "0.1.0-alpha.3" "$(field nightly_version "$out")" "nightly counts since tag"
assert_eq "0.1.0-alpha.3" "$(field effective_version "$out")" "effective is nightly"
assert_eq "0.1.0" "$(field base_version "$out")" "base stays numeric"
assert_eq "640" "$(field version_code "$out")" "version_code is total count"
assert_eq "v0.1.0" "$(field last_tag "$out")" "last tag spelled"

# nightly alpha sits on top of the bump candidate when one exists
out=$(compute_versions "0.1.0" 640 2 feat)
assert_eq "0.2.0-alpha.2" "$(field nightly_version "$out")" "nightly over candidate"
assert_eq "0.2.0" "$(field base_version "$out")" "base is candidate"

# promotion_version: the squash-title channel
assert_eq "0.1.0" "$(promotion_version 'chore(release): promote dev to main as v0.1.0 (#309)')" "token read from title"
assert_eq "" "$(promotion_version 'chore(release): promote dev to main (#309)')" "no token, no version"

echo "release-version: $checks checks, $failures failures"
[ "$failures" -eq 0 ]
