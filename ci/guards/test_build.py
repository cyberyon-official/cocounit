"""The Build workflow's decision to skip the matrix, run with a fake gh."""
import io
import os
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import check  # noqa: E402

WORKFLOW = check.ROOT / ".github" / "workflows" / "build.yml"
SCRIPT = textwrap.dedent(WORKFLOW.read_text(encoding="utf-8").rsplit("run: |\n", 1)[1])
TREE = "3b53bb3a"


class BuildDecision(unittest.TestCase):
    def decide(self, event="push", answer=(), gh_exit=0):
        """Returns (red, output, the decision written, gh's argv or None)."""
        tmp = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(tmp.cleanup)
        bin_dir, output, gh_log = Path(tmp.name, "bin"), Path(tmp.name, "output"), Path(tmp.name, "gh.log")
        bin_dir.mkdir()
        output.write_text("")
        lines = "".join(f"echo {tree}\n" for tree in answer)
        (bin_dir / "gh").write_text(
            f"#!/bin/sh\necho \"$@\" > '{gh_log.as_posix()}'\n{lines}exit {gh_exit}\n", newline="\n")
        (bin_dir / "gh").chmod(0o755)
        out = io.StringIO()
        env = {"GITHUB_EVENT_NAME": event, "GITHUB_REPOSITORY": "owner/repo", "TREE": TREE,
               "GITHUB_OUTPUT": output.as_posix(), "PATH": str(bin_dir) + os.pathsep + os.environ["PATH"]}
        with mock.patch.dict(os.environ, env):
            red = check.run_steps([{"name": "decide", "run": SCRIPT}], cwd=tmp.name, out=out)
        return red, out.getvalue(), output.read_text(), gh_log.read_text() if gh_log.exists() else None

    def test_push_whose_content_passed_skips_the_matrix(self):
        red, out, decision, query = self.decide(answer=("0000aaaa", TREE))
        self.assertEqual(red, [], out)
        self.assertEqual(decision, "already_passed=true\n")
        self.assertIn("actions/workflows/build.yml/runs?status=success", query)
        self.assertIn(".workflow_runs[].head_commit.tree_id", query)

    def test_anything_but_a_matching_push_builds(self):
        for case, fixture in (("other trees", {"answer": ("0000aaaa", TREE + "ff")}),
                              ("lookup fails", {"gh_exit": 1}),
                              ("no runs", {}),
                              ("manual dispatch", {"event": "workflow_dispatch", "answer": (TREE,)})):
            with self.subTest(case):
                red, out, decision, _ = self.decide(**fixture)
                self.assertEqual(red, [], out)
                self.assertEqual(decision, "already_passed=false\n")


if __name__ == "__main__":
    unittest.main()
