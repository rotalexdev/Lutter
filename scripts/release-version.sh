#!/usr/bin/env bash
# The version this commit is, from conventional commits since the last stable tag.
#
# Run by the nightly workflow's version job on `main` (full history + tags checked out).
# Prints `key=value` lines for `$GITHUB_OUTPUT`:
#
#   last_tag          vX.Y.Z of the newest reachable stable tag, or empty
#   bump              major | minor | patch | none
#   stable_version    X.Y.Z to publish as a release now, or empty when nothing bumped
#   nightly_version   X.Y.Z-alpha.N (N = commits since the stable tag) when not publishing
#   base_version      numeric X.Y.Z for jpackage, which cannot spell a prerelease suffix
#   effective_version stable_version when publishing, else nightly_version
#   publish_stable    true | false
#   version_code      total commit count (Android: monotonic however semver moves)
#
# Bump rules (semantic-release's defaults, with semver section 4 for 0.x):
#   breaking (`!` or a BREAKING CHANGE footer) -> major, or minor while major is 0
#   feat                                       -> minor
#   fix, perf                                  -> patch
#   anything else (docs, chore, ci, ...)       -> no bump
#
# Squash subjects on `dev` are conventional, so after a promotion the log range
# `<tag>..HEAD` on `main` sees every landed subject — unless the promotion itself
# landed as one squash commit, which is what this repository's merge settings now
# require. For that shape the promotion PR title carries the computed version
# (`promote dev to main as vX.Y.Z`, computed from `dev` before the PR opened) and
# `promotion_version` below reads it back: the title is the only channel a squash
# promotion leaves behind, so the title is where the version rides.
# With no stable tag yet the base is 0.0.0 and the whole history votes.
#
# Split by layer so the rules are testable without git: `classify_subject` and
# `compute_versions` are pure (scripts/test-release-version.sh drives them); only
# `main` touches the repository.

# breaking | feat | fix | none for one subject line. Bodies never reach this:
# a BREAKING CHANGE footer is detected by the caller over the whole range.
classify_subject() {
  local subject="$1"
  # Regexes live in variables: `[[ =~ ]]` misparses unquoted patterns carrying
  # literal parentheses, which every scoped subject (`feat(ci):`) has.
  local re_break='^[A-Za-z]+(\([^)]*\))?!:'
  local re_feat='^feat(\([^)]*\))?:'
  local re_fix='^(fix|perf)(\([^)]*\))?:'
  if [[ $subject =~ $re_break ]]; then
    echo breaking
  elif [[ $subject =~ $re_feat ]]; then
    echo feat
  elif [[ $subject =~ $re_fix ]]; then
    echo fix
  else
    echo none
  fi
}

_rank() {
  case "$1" in
    breaking) echo 3 ;;
    feat) echo 2 ;;
    fix) echo 1 ;;
    *) echo 0 ;;
  esac
}

# The strongest kind among subject lines on stdin.
strongest_kind() {
  local strongest="none" subject kind
  while IFS= read -r subject; do
    [ -n "$subject" ] || continue
    kind=$(classify_subject "$subject")
    if [ "$(_rank "$kind")" -gt "$(_rank "$strongest")" ]; then
      strongest="$kind"
    fi
  done
  echo "$strongest"
}

# compute_versions <last-stable-version| (empty for none)> <total-commits> <since-tag> <strongest-kind>
# Prints the key=value block documented at the top. Pure: no git, no clock.
compute_versions() {
  local last="$1" total="$2" since="$3" strongest="$4"
  local base="${last:-0.0.0}"
  local major minor patch
  IFS=. read -r major minor patch <<<"$base"

  local candidate="" bump="none"
  case "$strongest" in
    breaking)
      bump="major"
      # Semver section 4: before 1.0.0 a breaking change bumps the minor, because
      # 1.0.0 is the promise that the API is stable, not a counter of breakages.
      if [ "$major" -eq 0 ]; then candidate="$major.$((minor + 1)).0"; else candidate="$((major + 1)).0.0"; fi
      ;;
    feat)
      bump="minor"
      candidate="$major.$((minor + 1)).0"
      ;;
    fix)
      bump="patch"
      candidate="$major.$minor.$((patch + 1))"
      ;;
  esac

  local publish_stable="false" nightly_base="$base"
  if [ -n "$candidate" ]; then
    publish_stable="true"
    nightly_base="$candidate"
  fi
  local nightly="$nightly_base-alpha.$since"
  local effective="${candidate:-$nightly}"
  local last_tag=""
  [ -n "$last" ] && last_tag="v$last"

  echo "last_tag=$last_tag"
  echo "bump=$bump"
  echo "stable_version=$candidate"
  echo "nightly_version=$nightly"
  echo "base_version=$nightly_base"
  echo "effective_version=$effective"
  echo "publish_stable=$publish_stable"
  echo "version_code=$total"
}

# The highest vX.Y.Z tag reachable from HEAD, or empty before the first release.
last_stable_version() {
  local tag version best=""
  while IFS= read -r tag; do
    if [[ $tag =~ ^v([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
      version="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.${BASH_REMATCH[3]}"
      if [ -z "$best" ] || [ "$(printf '%s\n%s\n' "$best" "$version" | sort -V | tail -1)" = "$version" ]; then
        best="$version"
      fi
    fi
  done < <(git tag --merged HEAD --list 'v*.*.*')
  echo "$best"
}

# The version a promotion title carries (`... promote dev to main as vX.Y.Z`), or empty.
# The optional `(#N)` tail is GitHub's squash suffix, appended after this script last sees the title.
promotion_version() {
  local subject="$1"
  local re='promote dev to main as v([0-9]+\.[0-9]+\.[0-9]+)( \(#[0-9]+\))?$'
  if [[ $subject =~ $re ]]; then
    echo "${BASH_REMATCH[1]}"
  fi
}

main() {
  local last last_tag="" range
  last=$(last_stable_version)
  # A squash promotion lands as one commit whose subject is the PR title; when that
  # title carries the version computed on `dev`, it outranks the subject scan below,
  # which would see only the promotion chore itself and bump nothing.
  local promoted
  promoted=$(promotion_version "$(git log -1 --format=%s)")
  if [ -n "$promoted" ]; then
    local bump="minor"
    if [ -n "$last" ]; then
      local lmaj lmin lpat pmaj pmin ppat
      IFS=. read -r lmaj lmin lpat <<<"$last"
      IFS=. read -r pmaj pmin ppat <<<"$promoted"
      if [ "$pmaj" != "$lmaj" ]; then bump="major";
      elif [ "$pmin" != "$lmin" ]; then bump="minor";
      else bump="patch"; fi
    fi
    echo "last_tag=$( [ -n "$last" ] && echo "v$last" )"
    echo "bump=$bump"
    echo "stable_version=$promoted"
    echo "nightly_version=$promoted-alpha.0"
    echo "base_version=$promoted"
    echo "effective_version=$promoted"
    echo "publish_stable=true"
    echo "version_code=$(git rev-list --count HEAD)"
    return 0
  fi
  if [ -n "$last" ]; then
    last_tag="v$last"
    range="$last_tag..HEAD"
  else
    range="HEAD"
  fi

  # A BREAKING CHANGE footer anywhere in the range outranks every subject, which is
  # why this scans commit messages wholesale instead of feeding bodies to the classifier.
  local strongest
  if git log -E --grep='^BREAKING[ -]CHANGE:' --format=%s "$range" | grep -q .; then
    strongest="breaking"
  else
    strongest=$(git log --format=%s "$range" | strongest_kind)
  fi

  local since total
  since=$(git rev-list --count "$range")
  total=$(git rev-list --count HEAD)
  compute_versions "$last" "$total" "$since" "$strongest"
}

if [[ "${BASH_SOURCE[0]}" == "${0}" ]]; then
  main
fi
