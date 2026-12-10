"""Derives a semantic release version from conventional commit subjects."""

from __future__ import annotations

import argparse
import datetime
import json
import re
import sys
from typing import TextIO

CONVENTIONAL = re.compile(
    r"^(?P<type>feat|fix|perf|refactor|build|ci|docs|test|chore|revert)"
    r"(?:\((?P<scope>[^()]+)\))?(?P<breaking>!)?: (?P<subject>.+)$"
)
SEMANTIC = re.compile(r"^(?P<major>\d+)\.(?P<minor>\d+)\.(?P<patch>\d+)$")
DATE = re.compile(r"^\d{8}$")

PATCH = 0
MINOR = 1
MAJOR = 2


def parse_base(text: str) -> tuple[int, int, int]:
    """Parses a semantic base version, with or without a leading v."""
    match = SEMANTIC.match(text[1:] if text.startswith("v") else text)
    if match is None:
        raise ValueError(f"invalid base version: {text}")
    return int(match.group("major")), int(match.group("minor")), int(match.group("patch"))


def release_level(subjects: list[str]) -> int:
    """The highest bump the conventional subjects ask for."""
    level = PATCH
    for subject in subjects:
        match = CONVENTIONAL.match(subject.strip())
        if match is None:
            continue
        if match.group("breaking"):
            level = MAJOR
        elif match.group("type") == "feat":
            level = max(level, MINOR)
    return level


def bump(base: tuple[int, int, int], level: int) -> tuple[int, int, int]:
    """Applies one bump to a semantic version."""
    major, minor, patch = base
    if level == MAJOR:
        return major + 1, 0, 0
    if level == MINOR:
        return major, minor + 1, 0
    return major, minor, patch + 1


def parse_date(text: str) -> datetime.date:
    """Validates a yyyyMMdd date."""
    if DATE.match(text) is None:
        raise ValueError(f"invalid date: {text}")
    return datetime.datetime.strptime(text, "%Y%m%d").date()


def version_code(version: tuple[int, int, int], channel: str, day: datetime.date | None) -> int:
    """The Android version code for a stable release or a nightly.

    A nightly carries the date as its version code so every build supersedes
    the previous one without exposing the date in the release name.
    """
    if channel == "nightly":
        if day is None:
            raise ValueError("a nightly needs a date")
        return int(day.strftime("%Y%m%d"))
    major, minor, patch = version
    if minor > 999 or patch > 999:
        raise ValueError("the version code scheme supports minor and patch up to 999")
    return major * 1_000_000 + minor * 1_000 + patch


def derive(subjects: list[str], base: str, channel: str, date: str | None) -> dict[str, object]:
    """The version, version code and channel of one release."""
    version = bump(parse_base(base), release_level(subjects))
    name = ".".join(str(part) for part in version)
    day = None
    if channel == "nightly":
        if date is None:
            raise ValueError("a nightly needs a date")
        day = parse_date(date)
        name = f"{name}-nightly.{date}"
    return {
        "version": name,
        "version_code": version_code(version, channel, day),
        "channel": channel,
    }


def main(
    argv: list[str],
    stdin: TextIO = sys.stdin,
    stdout: TextIO = sys.stdout,
    stderr: TextIO = sys.stderr,
) -> int:
    """Reads commit subjects from stdin and prints the derived version."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True)
    parser.add_argument("--channel", choices=("stable", "nightly"), default="stable")
    parser.add_argument("--date")
    parser.add_argument("--date-suffix", action="store_true", help="nightly names carry the date suffix (the default shape)")
    parser.add_argument("--format", choices=("json", "actions"), default="json")
    arguments = parser.parse_args(argv[1:])
    subjects = [line.strip() for line in stdin.read().splitlines() if line.strip()]
    try:
        result = derive(subjects, arguments.base, arguments.channel, arguments.date)
    except ValueError as error:
        print(f"error: {error}", file=stderr)
        return 1
    if arguments.format == "actions":
        for key in ("version", "version_code", "channel"):
            print(f"{key}={result[key]}", file=stdout)
    else:
        print(json.dumps(result, sort_keys=True), file=stdout)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
