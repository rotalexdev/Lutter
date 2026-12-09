#!/usr/bin/env python3
"""The version this commit is, from conventional commits since the last stable tag.

Run by the nightly workflow's version job on `main` (full history + tags checked out).
Prints `key=value` lines for `$GITHUB_OUTPUT`:

  last_tag          vX.Y.Z of the newest reachable stable tag, or empty
  bump              major | minor | patch | none
  stable_version    X.Y.Z to publish as a release now, or empty when nothing bumped
  nightly_version   X.Y.Z-alpha.N (N = commits since the stable tag) when not publishing
  base_version      numeric X.Y.Z for jpackage, which cannot spell a prerelease suffix
  effective_version stable_version when publishing, else nightly_version
  publish_stable    true | false
  version_code      total commit count (Android: monotonic however semver moves)

Bump rules (semantic-release's defaults, with semver section 4 for 0.x):
  breaking (`!` or a BREAKING CHANGE footer) -> major, or minor while major is 0
  feat                                       -> minor
  fix, perf                                  -> patch
  anything else (docs, chore, ci, ...)       -> no bump

Squash subjects on `dev` are conventional, so after a promotion the log range
`<tag>..HEAD` on `main` sees every landed subject. With no stable tag yet the base
is 0.0.0 and the whole history votes: the first publish after this lands is v0.1.0.
"""

from __future__ import annotations

import re
import subprocess
import sys

CONVENTIONAL = re.compile(r"^(\w+)(\([^)]*\))?(!)?:")
BREAKING_FOOTER = re.compile(r"^BREAKING[ -]CHANGE:", re.MULTILINE)
TAG = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")


def classify(subject: str, body: str) -> str:
    """breaking | feat | fix | none for one commit message."""
    if BREAKING_FOOTER.search(body):
        return "breaking"
    match = CONVENTIONAL.match(subject)
    if not match:
        return "none"
    kind, _, bang = match.group(1), match.group(2), match.group(3)
    if bang:
        return "breaking"
    if kind == "feat":
        return "feat"
    if kind in ("fix", "perf"):
        return "fix"
    return "none"


def _fmt(version: tuple[int, int, int]) -> str:
    return ".".join(str(part) for part in version)


def bump_version(last: tuple[int, int, int], kind: str) -> tuple[int, int, int] | None:
    major, minor, patch = last
    if kind == "breaking":
        # Semver section 4: before 1.0.0 a breaking change bumps the minor, because
        # 1.0.0 is the promise that the API is stable, not a counter of breakages.
        return (0, minor + 1, 0) if major == 0 else (major + 1, 0, 0)
    if kind == "feat":
        return (major, minor + 1, 0)
    if kind == "fix":
        return (major, minor, patch + 1)
    return None


def compute(
    last_stable: tuple[int, int, int] | None,
    commits: list[tuple[str, str]],
    total_count: int,
) -> dict[str, str]:
    """Pure core: (last stable tag, since-tag messages, total count) -> versions."""
    base = last_stable or (0, 0, 0)
    rank = {"none": 0, "fix": 1, "feat": 2, "breaking": 3}
    strongest = "none"
    for subject, body in commits:
        kind = classify(subject, body)
        if rank[kind] > rank[strongest]:
            strongest = kind

    candidate = bump_version(base, strongest)
    since = len(commits)
    publish_stable = candidate is not None
    stable = _fmt(candidate) if candidate else ""
    nightly_base = candidate or base
    nightly = f"{_fmt(nightly_base)}-alpha.{since}"
    return {
        "last_tag": f"v{_fmt(last_stable)}" if last_stable else "",
        "bump": {"breaking": "major", "feat": "minor", "fix": "patch"}.get(strongest, "none")
        if publish_stable
        else "none",
        "stable_version": stable,
        "nightly_version": nightly,
        "base_version": _fmt(nightly_base),
        "effective_version": stable or nightly,
        "publish_stable": "true" if publish_stable else "false",
        "version_code": str(total_count),
    }


def _git(*args: str) -> str:
    return subprocess.run(
        ["git", *args], capture_output=True, text=True, check=True
    ).stdout


def last_stable_tag() -> tuple[int, int, int] | None:
    """The highest vX.Y.Z tag reachable from HEAD, or None before the first release."""
    reachable = _git("tag", "--merged", "HEAD", "--list", "v*.*.*")
    versions = [
        tuple(int(part) for part in match.groups())
        for line in reachable.splitlines()
        if (match := TAG.match(line.strip()))
    ]
    return max(versions) if versions else None


def commits_since(tag: tuple[int, int, int] | None) -> list[tuple[str, str]]:
    """(subject, body) for every commit in `<tag>..HEAD`, oldest tagging aside."""
    rev = f"v{_fmt(tag)}..HEAD" if tag else "HEAD"
    raw = _git("log", "--format=%s%x1f%b%x1e", rev)
    commits = []
    for record in raw.split("\x1e"):
        record = record.strip("\n")
        if not record.strip():
            continue
        subject, _, body = record.partition("\x1f")
        commits.append((subject.strip(), body.strip()))
    return commits


def main() -> int:
    tag = last_stable_tag()
    since = commits_since(tag)
    total = int(_git("rev-list", "--count", "HEAD").strip())
    for key, value in compute(tag, since, total).items():
        print(f"{key}={value}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
