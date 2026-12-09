"""The release workflow's script, run on a local origin with a fake ./mvnw and gh."""
import io
import os
import subprocess
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import check  # noqa: E402

WORKFLOW = check.ROOT / ".github" / "workflows" / "release.yml"
SCRIPT = textwrap.dedent(WORKFLOW.read_text(encoding="utf-8").split("run: |\n", 1)[1])
MAVEN_ARGS = ("-B -V -ntp -P release clean deploy -DskipTests -Dinvoker.skip=true -DautoPublish=true"
              " -DwaitUntil=validated -DwaitMaxTime=5400")


def git(cwd, *args):
    return subprocess.run(["git", "-c", "user.name=a", "-c", "user.email=a@b", *args], cwd=cwd,
                          check=True, capture_output=True, text=True).stdout


def marked_lines(repo, ref):
    return git(repo, "grep", "-h", "CocounitVersion", ref, "--", "*pom.xml").splitlines()


class Release(unittest.TestCase):
    def setUp(self):
        env = {"GIT_CONFIG_GLOBAL": os.devnull, "GIT_CONFIG_NOSYSTEM": "1", "LC_ALL": "C",
               "GITHUB_ACTOR": "someone", "GITHUB_REPOSITORY": "owner/repo", "GITHUB_SHA": "c0ffee"}
        patcher = mock.patch.dict(os.environ, env)
        patcher.start()
        self.addCleanup(patcher.stop)

    def release(self, choice="patch", ref="refs/heads/main", version="1.1.1-SNAPSHOT", maven_exit=0,
                tag_on_origin=False, main_moved=False, build_runs=1):
        """Returns (red, output, origin, refs of origin before the run, what Maven saw or None).

        build_runs is the count of green Build runs gh answers; None makes gh fail."""
        tmp = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(tmp.cleanup)
        origin, work = Path(tmp.name, "origin.git"), Path(tmp.name, "work")
        git(tmp.name, "init", "-q", "--bare", "-b", "main", str(origin))
        git(tmp.name, "clone", "-q", str(origin), str(work))
        git(work, "checkout", "-q", "-B", "main")
        for folder, element in ((".", "version"), ("it's a&b=c,d", "cocounitVersion")):
            (work / folder).mkdir(exist_ok=True)
            (work / folder / "pom.xml").write_text(
                f"<version>9</version>\n<{element}>{version}</{element}> <!-- CocounitVersion -->\n", newline="\n")
        (work / "mvnw").write_text(
            "#!/bin/sh\n{ echo \"$@\"; grep CocounitVersion pom.xml; "
            f"git ls-remote origin; }} > ../maven.log\nexit {maven_exit}\n", newline="\n")
        (work / "mvnw").chmod(0o755)
        bin_dir = Path(tmp.name, "bin")
        bin_dir.mkdir()
        (bin_dir / "gh").write_text(
            "#!/bin/sh\necho \"$@\" > ../gh.log\n" + ("exit 1\n" if build_runs is None else f"echo {build_runs}\n"),
            newline="\n")
        (bin_dir / "gh").chmod(0o755)
        git(work, "add", "*pom.xml")
        git(work, "commit", "-qm", "start")
        git(work, "push", "-q", "origin", "main")
        if tag_on_origin:
            git(origin, "tag", "v1.1.1", "main")
        if main_moved:
            other = Path(tmp.name, "other")
            git(tmp.name, "clone", "-q", str(origin), str(other))
            git(other, "commit", "-q", "--allow-empty", "-m", "meanwhile")
            git(other, "push", "-q", "origin", "main")
        before = git(origin, "ls-remote", ".")
        out = io.StringIO()
        with mock.patch.dict(os.environ, {"NEXT": choice, "GITHUB_REF": ref,
                                          "PATH": str(bin_dir) + os.pathsep + os.environ["PATH"]}):
            red = check.run_steps([{"name": "release", "run": SCRIPT}], cwd=work, out=out)
        log = Path(tmp.name, "maven.log")
        return red, out.getvalue(), origin, before, log.read_text() if log.exists() else None

    def test_tag_and_next_version_follow_the_publication(self):
        for choice, following in (("patch", "1.1.2-SNAPSHOT"), ("minor", "1.2.0-SNAPSHOT"),
                                  ("major", "2.0.0-SNAPSHOT")):
            with self.subTest(choice):
                red, out, origin, before, maven = self.release(choice=choice)
                self.assertEqual(red, [], out)
                args, seen, *refs = maven.splitlines()
                self.assertEqual(args, MAVEN_ARGS)
                self.assertIn(">1.1.1<", seen)
                self.assertEqual(refs, before.splitlines())
                for ref, expected in (("v1.1.1", "1.1.1"), ("main", following)):
                    lines = marked_lines(origin, ref)
                    self.assertEqual(len(lines), 2)
                    for line in lines:
                        self.assertIn(f">{expected}<", line)

    def test_failed_release_pushes_nothing(self):
        for case, fixture in (("another branch", {"ref": "refs/heads/x"}), ("released version", {"version": "1.1.1"}),
                              ("maven fails", {"maven_exit": 1})):
            with self.subTest(case):
                red, out, origin, before, maven = self.release(**fixture)
                self.assertEqual(red, ["release"])
                self.assertEqual(git(origin, "ls-remote", "."), before)
                if case == "maven fails":
                    self.assertIn("Check the Portal", out)
                else:
                    self.assertIsNone(maven)

    def test_release_refused_until_build_passed_on_the_commit(self):
        for case, build_runs in (("not green", 0), ("query fails", None)):
            with self.subTest(case):
                red, out, origin, before, maven = self.release(build_runs=build_runs)
                self.assertEqual(red, ["release"])
                self.assertIsNone(maven)
                self.assertEqual(git(origin, "ls-remote", "."), before)
                query = Path(origin.parent, "gh.log").read_text()
                self.assertIn("/actions/workflows/build.yml/runs?head_sha=c0ffee&status=success", query)
                self.assertIn("Build has not passed on c0ffee" if case == "not green"
                              else "Cannot read the Build runs of c0ffee", out)

    def test_rejected_push_says_what_is_left(self):
        for rejected, pushed, fixture in (("refs/tags/v1.1.1", "main", {"tag_on_origin": True}),
                                          ("refs/heads/main", "v1.1.1", {"main_moved": True})):
            with self.subTest(rejected):
                red, out, origin, _, _ = self.release(**fixture)
                self.assertEqual(red, ["release"])
                self.assertIn("1.1.1 is validated by Central", out)
                self.assertTrue([line for line in out.splitlines()
                                 if line.strip().startswith("!") and rejected in line], out)
                lines = marked_lines(origin, pushed)
                self.assertEqual(len(lines), 2)
                for line in lines:
                    self.assertIn(">1.1.2-SNAPSHOT<" if pushed == "main" else ">1.1.1<", line)


if __name__ == "__main__":
    unittest.main()
