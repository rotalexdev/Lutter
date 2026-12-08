#!/usr/bin/env python3
"""Bump rules for release_version.py, on synthetic commit messages (no git, no clock)."""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from release_version import classify, compute


def since(*subjects):
    return [(s, "") for s in subjects]


class ClassifyTest(unittest.TestCase):
    def test_kinds(self):
        self.assertEqual("feat", classify("feat(ci): promote gates", ""))
        self.assertEqual("feat", classify("feat: add editor", ""))
        self.assertEqual("fix", classify("fix(analysis): off by one", ""))
        self.assertEqual("fix", classify("perf(codegen): stream printer", ""))
        self.assertEqual("none", classify("docs: wording", ""))
        self.assertEqual("none", classify("Merge pull request #301 from dev", ""))

    def test_breaking_spellings(self):
        self.assertEqual("breaking", classify("feat!: drop v1 format", ""))
        self.assertEqual("breaking", classify("fix(api)!: rename field", ""))
        self.assertEqual("breaking", classify("feat: add", "body\n\nBREAKING CHANGE: gone"))
        self.assertEqual("breaking", classify("feat: add", "BREAKING-CHANGE: gone"))


class ComputeTest(unittest.TestCase):
    def test_no_tag_yet_bumps_from_zero(self):
        out = compute(None, since("feat(ci): gates", "fix: typo"), 625)
        self.assertEqual("0.1.0", out["stable_version"])
        self.assertEqual("true", out["publish_stable"])
        self.assertEqual("", out["last_tag"])

    def test_breaking_in_zero_x_bumps_minor(self):
        out = compute((0, 1, 0), since("feat!: new format"), 700)
        self.assertEqual("0.2.0", out["stable_version"])
        self.assertEqual("major", out["bump"])

    def test_breaking_after_one_bumps_major(self):
        out = compute((1, 2, 3), since("fix!: new format"), 700)
        self.assertEqual("2.0.0", out["stable_version"])

    def test_feat_and_fix_only(self):
        self.assertEqual("1.3.0", compute((1, 2, 3), since("feat: x"), 1)["stable_version"])
        self.assertEqual("1.2.4", compute((1, 2, 3), since("fix: x", "docs: y"), 1)["stable_version"])

    def test_no_bump_publishes_nightly_alpha(self):
        out = compute((0, 1, 0), since("docs: a", "chore: b", "ci: c"), 640)
        self.assertEqual("", out["stable_version"])
        self.assertEqual("false", out["publish_stable"])
        self.assertEqual("0.1.0-alpha.3", out["nightly_version"])
        self.assertEqual("0.1.0-alpha.3", out["effective_version"])
        self.assertEqual("0.1.0", out["base_version"])
        self.assertEqual("640", out["version_code"])
        self.assertEqual("v0.1.0", out["last_tag"])

    def test_nightly_alpha_counts_since_tag_on_top_of_candidate(self):
        out = compute((0, 1, 0), since("feat: x", "docs: y"), 640)
        self.assertEqual("0.2.0-alpha.2", out["nightly_version"])
        self.assertEqual("0.2.0", out["base_version"])


if __name__ == "__main__":
    unittest.main()
