"""The bench that compares test selection tools, run with a fake Maven."""
import contextlib
import csv
import datetime
import hashlib
import io
import json
import os
import re
import stat
import subprocess
import sys
import tempfile
import types
import unittest
import xml.etree.ElementTree as ElementTree
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "bench"))
import bench  # noqa: E402
from _repo import assert_listed_exactly, counted_sites  # noqa: E402

POM = "<project><artifactId>tiny</artifactId></project>"


def profiled(executions=""):
    """The POM with Cocounit in its profile `cocounit`."""
    return ("<project><artifactId>tiny</artifactId><profiles><profile><id>cocounit</id><build><plugins><plugin>"
            f"<artifactId>cocounit-maven-plugin</artifactId>{executions}</plugin></plugins></build></profile>"
            "</profiles></project>")


BOUND = "<executions><execution><id>cocounit</id><goals><goal>select</goal></goals></execution></executions>"


def main_file(name):
    return f"src/main/java/x/{name}.java"


def test_file(name):
    return f"src/test/java/x/{name}Test.java"


def git(directory, *arguments):
    return subprocess.run(["git", "-C", str(directory), "-c", "user.name=test", "-c", "user.email=test@localhost",
                           "-c", "core.autocrlf=false", *arguments],
                          check=True, capture_output=True, text=True).stdout.strip()


class FakeMaven:
    """Stands for `bench.run`: "builds" a project of one-line sources.

    Test class `ATest` runs `A`: it fails when `A` holds "bug", and the build
    fails when a source holds "syntax error". A tool keeps the sources it saw in
    `state.json`, and later runs only the test classes whose sources changed.
    A test class whose source holds "integration" runs only in a build to `verify`.
    `jfr print` answers with the recording's own text, and fails on a name holding "unreadable".
    """

    def __init__(self):
        self.builds = []  # (log name, files before, files after, dates of the sources before)
        self.stopped = None  # artifact of a tool that stops every build
        self.blind = {}  # artifact of a tool: the test class it wrongly skips
        self.recordings = {}  # log name: {file name: text} written in a recording folder
        self.commands = {}  # log name: (command, JAVA_TOOL_OPTIONS)
        self.active_profiles = set()  # ids of the POM's profiles Maven activates
        self.answers_profiles = True  # whether help:active-profiles succeeds
        self.running = False

    def __call__(self, command, directory, log, environment):
        log = Path(log)
        if Path(command[0]).stem == "jfr":
            recording = Path(command[-1])
            failed = "unreadable" in recording.name
            log.write_text("jfr: cannot read" if failed else recording.read_text(encoding="utf-8"), encoding="utf-8")
            return int(failed), 1.0
        assert not self.running, "two builds overlap"
        self.running = True
        directory = Path(directory)
        options = environment.get("JAVA_TOOL_OPTIONS", "")
        self.commands[log.stem] = (command, options)
        if bench.ACTIVE_PROFILES in command:
            self.running = False
            log.write_text("[INFO] BUILD SUCCESS" if self.answers_profiles else "[ERROR] no help plugin",
                           encoding="utf-8")
            if self.answers_profiles:
                answer = Path(next(part for part in command if part.startswith("-Doutput="))[len("-Doutput="):])
                answer.write_text("".join(f" - {id_} (source: x:tiny:1)\n" for id_ in self.active_profiles),
                                  encoding="utf-8")
            return int(not self.answers_profiles), 1.0
        if folder := re.search(r"filename=(\S+)", options):
            for name, text in self.recordings.get(log.stem, {}).items():
                Path(folder[1], name).write_text(text, encoding="utf-8")
        assert " " not in directory.name, "a space in the folder of one tool alone"
        before, dates = self.files(directory), self.dates(directory)
        if "Probe" in command:
            code, text = 0, self.probe(directory, traced="-" not in command)
        else:
            code, text = self.build(directory, command)
        log.write_text(text, encoding="utf-8")
        if "Probe" not in command:
            self.builds.append((log.stem, before, self.files(directory), dates))
        self.running = False
        return code, 10.0

    def files(self, directory):
        """Every file but the reports and what git or the bench puts in place."""
        return {path.relative_to(directory).as_posix(): path.read_text(encoding="utf-8")
                for path in directory.rglob("*") if path.is_file() and path.name != "pom.xml"
                and not {".git", "surefire-reports", "failsafe-reports"} & set(path.parts)}

    def dates(self, directory):
        return {path.name: path.stat().st_mtime_ns for path in directory.glob("src/**/*.java")}

    def sources(self, directory):
        return {path.stem: path.read_text(encoding="utf-8") for path in sorted(directory.glob("src/**/*.java"))}

    def build(self, directory, command):
        sources, log = self.sources(directory), []
        if any("syntax error" in text for text in sources.values()):
            return 1, "[ERROR] Failed to execute goal org.example:compiler:1:compile (default) on project tiny: no"
        selected = [name for name in sources if name.endswith("Test")
                    and ("verify" in command or "integration" not in sources[name])]
        project = ElementTree.parse(directory / "pom.xml").getroot()
        # Without a goal, a profile's tool runs only through the bench's own declaration.
        for profile in project.iterfind("profiles/profile"):
            for plugins in profile.iter("plugins"):
                for plugin in list(plugins):
                    if profile.findtext("id") not in self.active_profiles or plugin.find(".//goal") is None:
                        plugins.remove(plugin)
        pom = ElementTree.tostring(project, encoding="unicode")
        for _, _, goal, artifact, _ in list(bench.TOOLS.values())[1:]:
            if artifact in pom:
                if artifact == self.stopped:
                    return 1, "[INFO] Scanning\n[ERROR] forkMode\n[ERROR] \n[ERROR] Re-run Maven with -X"
                recorded = (directory / "state.json").exists()
                log.append(f"[INFO] --- {goal} (bench) @ tiny ---")
                selected = [name for name in self.select(directory, sources, selected)
                            if not recorded or name != self.blind.get(artifact)]
        if "-DforkCount=1" in command:
            (directory.parent / "trace.exec").write_bytes(b"")
        for number, name in enumerate(selected):
            failures = int("bug" in sources[name[:-len("Test")]])
            kind = "failsafe" if "integration" in sources[name] else "surefire"
            report = directory / "target" / f"{kind}-reports" / f"TEST-x.{name}.xml"
            report.parent.mkdir(parents=True, exist_ok=True)
            report.write_text(f'<testsuite name="x.{name}" tests="1" errors="0" failures="{failures}"/>')
            os.utime(report, (1000 + number, 1000 + number))
        return 0, "\n".join(log)

    def select(self, directory, sources, test_classes):
        state, first_run = directory / "state.json", directory / "first-run-only"
        if state.exists():
            seen = json.loads(state.read_text(encoding="utf-8"))
            test_classes = [name for name in test_classes
                            if any(seen.get(source) != sources[source] for source in (name, name[:-len("Test")]))]
            first_run.unlink(missing_ok=True)
            (directory / "later-run").write_text("", encoding="utf-8")
        else:
            first_run.write_text("", encoding="utf-8")
        state.write_text(json.dumps(sources), encoding="utf-8")
        return test_classes

    def probe(self, directory, traced):
        lines, sources = ["session\t0"] if traced else [], self.sources(directory)  # Maven's own session
        for name, text in sources.items():
            file = f"target/{'test-' if name.endswith('Test') else ''}classes/x/{name}.class"
            lines += [f"class\t{file}\t{hashlib.sha256(text.encode()).hexdigest()}", f"code\t{file}\t{name}.java\t1"]
        for number, name in enumerate([name for name in sources if name.endswith("Test")] if traced else []):
            lines += [f"session\t{(1000 + number) * 1000}", f"ran\ttarget/test-classes/x/{name}.class\t{name}.java\t1",
                      f"ran\ttarget/classes/x/{name[:-4]}.class\t{name[:-4]}.java\t1"]
        return "\n".join(lines)


H2, APP = ("org/h2/store/FileStore", "java/net/URLClassLoader"), "sun/misc/Launcher$AppClassLoader"


def fake_jdk(folder):
    """A JDK whose `bin/jfr` `shutil.which` finds."""
    jfr = folder / "jdk-with-jfr" / "bin" / ("jfr.exe" if os.name == "nt" else "jfr")
    jfr.parent.mkdir(parents=True, exist_ok=True)
    jfr.write_bytes(b"")
    jfr.chmod(0o755)
    return jfr.parents[1]


def event(kind, *frames, truncated=False, **values):
    """An event as 8u382's `jfr print --json` writes it; a frame is (class, class of its loader)."""
    stack = {"truncated": truncated, "frames": [
        {"method": {"type": {"name": name, "classLoader": loader and {"type": {"name": loader}, "name": None}}}}
        for name, loader in frames]}
    return {"type": kind, "values": {**values, "stackTrace": stack}}


def comparison_section():
    """The README section that explains the bench."""
    readme = (bench.ROOT / "README.md").read_text(encoding="utf-8")
    return readme.split("### Compare with other tools")[1].split("\n## ")[0]


def recording(java_arguments, *events):
    return json.dumps({"recording": {"events": [
        {"type": "jdk.JVMInformation", "values": {"javaArguments": java_arguments, "jvmArguments": "-Dsecret=1"}},
        *events]}})


class Replays(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(temporary.cleanup)
        self.folder = Path(temporary.name).resolve()
        self.source = self.folder / "project"
        self.source.mkdir()
        git(self.source, "init", "-q", "-b", "main")
        self.maven = FakeMaven()

    def commit(self, subject, pom=POM, **sources):
        """Commits the given sources, named without folder, with the POM; returns the commit."""
        for name, text in {**sources, "pom": pom}.items():
            path = self.source / ("pom.xml" if name == "pom" else
                                  test_file(name[:-len("Test")]) if name.endswith("Test") else main_file(name))
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8", newline="\n")
        git(self.source, "add", "-A")
        git(self.source, "commit", "-q", "-m", subject)
        return git(self.source, "rev-parse", "HEAD")

    def replay(self, reference, changes, rounds=2, jdk="jdk", arguments=(), **options):
        """Replays with the fake Maven; returns the rows of results.csv.

        The JDK `jdk` has no `jfr`. `self.printed` stands for `print`, `self.environment` for the builds' one.
        """
        results, probe = self.folder / "results", self.folder / "results" / "probe"
        (probe / "target" / "dependency").mkdir(parents=True)
        (probe / "target" / "dependency" / "org.jacoco.agent-1-runtime.jar").write_bytes(b"")
        self.environment = {"JAVA_HOME": str(jdk)}
        with mock.patch.object(bench, "run", self.maven), mock.patch("builtins.print") as self.printed:
            bench.replay(results, self.source, reference, changes, None, probe, list(arguments), self.environment,
                         [("Head commit", changes[-1][1])], rounds=rounds, **options)
        with open(results / "results.csv", encoding="utf-8", newline="") as rows:
            return list(csv.DictReader(rows))

    def run_main(self, *arguments, java=8):
        """Runs `bench.main` without git, Maven or Java; returns its call of `replay`.

        `self.probe_command` is what Maven got to build the probe and find Cocounit,
        `self.pom` the POM Cocounit's builds get. Maven finds every version but 9.9.9.
        `self.cleaned` stands for the cleanup, `self.printed` for `print`.
        """
        versions = ("Apache Maven 3.9.16 (abc)\nMaven home: /home/me/.m2/maven\n"
                    "Java version: 1.8.0_382, vendor: Temurin, runtime: /home/me/jdk/jre\n")

        def maven(directory, log, environment, *command):
            if "compile" not in command:
                return 0, 1.0
            self.probe_command = command
            version = command[-1].rpartition(":")[2]
            if version == "9.9.9":
                return 1, 1.0
            agent = directory / "target" / "dependency" / "org.jacoco.agent-0.8.16-runtime.jar"
            for file in (agent, *bench.cocounit_files(directory.parent / "repository", version)):
                if not file.exists():
                    file.parent.mkdir(parents=True, exist_ok=True)
                    file.write_text(f"published {file.name}", encoding="utf-8")
            return 0, 1.0

        def keep_pom(*_, **__):
            pom = self.folder / "given-pom.xml"
            pom.write_text(POM, encoding="utf-8")
            bench.edit_pom(pom, "Cocounit", None)
            self.pom = pom.read_text(encoding="utf-8")

        with mock.patch.object(bench, "git"), mock.patch.object(bench, "java_version", return_value=java), \
                mock.patch.object(bench, "maven", side_effect=maven), mock.patch.dict(bench.TOOLS), \
                mock.patch.object(bench, "read_log", return_value=versions), \
                mock.patch.object(bench, "reversed_commits", return_value=[("fix", "c1", True)]), \
                mock.patch.object(bench, "first_parent_commits", return_value=("ref", [("one", "c2", None)])), \
                mock.patch.object(bench, "replay", side_effect=keep_pom) as replay, \
                mock.patch.object(bench, "clean") as self.cleaned, mock.patch("builtins.print") as self.printed:
            bench.main([*arguments, "--jdk", str(self.folder)])
        return replay.call_args

    def test_every_reverse_case_starts_from_the_recorded_state(self):
        self.commit("start", A="bug", B="bug", C="old", D="syntax error", ATest="1", BTest="1", CTest="1", DTest="1")
        cases = [("fix", self.commit("fix A", A="good", ATest="2"), True),
                 ("no effect", self.commit("change B", B="good", BTest="2"), False),
                 ("harmless fix", self.commit("change C", C="new", CTest="2"), True),
                 ("uncompilable", self.commit("fix D", D="good", DTest="2"), True)]
        tag = git(self.source, "rev-parse", "HEAD")

        rows = self.replay(tag, bench.reversed_commits(self.source, tag, cases))

        for tool in list(bench.TOOLS)[1:]:
            [(_, _, recorded, recorded_dates)] = [build for build in self.maven.builds
                                                  if build[0] == f"first-run-{tool}"]
            for number, name, text in ((1, "A", "bug"), (2, "B", "bug"), (3, "C", "old")):
                for round_number in (1, 2):
                    with self.subTest(tool=tool, case=name, round=round_number):
                        [(_, before, _, dates)] = [build for build in self.maven.builds
                                                   if build[0] == f"round-{round_number}-case-{number}-{tool}"]
                        self.assertEqual(before, {**recorded, main_file(name): text})
                        self.assertEqual({source for source in dates if dates[source] != recorded_dates[source]},
                                         {f"{name}.java"})
            ran = [row["test classes run"] for row in rows if row["tool"] == tool]
            self.assertEqual(ran, ["x.ATest", "x.BTest", "x.CTest"] * 2)
        notes = {row["change"].split(" (")[0]: row["note"] for row in rows}
        self.assertEqual(notes, {
            "fix": "", "no effect": "invalid: fails without selection though nothing should: x.BTest",
            "harmless fix": "invalid: no test class fails without selection",
            "uncompilable": "invalid: does not build without selection"})

    def test_every_tool_gets_the_same_build_or_the_bench_stops(self):
        managed = ("<project><build><pluginManagement><plugins><plugin><artifactId>maven-surefire-plugin"
                   "</artifactId><version>1</version><configuration><runOrder>random</runOrder></configuration>"
                   "</plugin></plugins></pluginManagement><plugins><plugin>"
                   "<artifactId>maven-surefire-plugin</artifactId><version>2</version></plugin></plugins>"
                   "</build></project>")
        declared = "<project><build><plugins><plugin><artifactId>{}</artifactId></plugin></plugins></build></project>"
        pom = self.folder / "pom.xml"
        artifacts = dict(zip(list(bench.TOOLS)[1:], bench.TOOL_ARTIFACTS))

        for text in (managed, "<project/>"):
            for tool, artifact in artifacts.items():
                with self.subTest(tool=tool, pom=text[:30]):
                    pom.write_text(text, encoding="utf-8")
                    bench.edit_pom(pom, tool, "2.22.2")
                    with_tool = ElementTree.parse(pom).getroot()
                    pom.write_text(text, encoding="utf-8")
                    bench.edit_pom(pom, bench.NONE, "2.22.2")
                    plain = ElementTree.parse(pom).getroot()
                    plugins = with_tool.find("build/plugins")
                    self.assertEqual(plugins[0].findtext("artifactId"), artifact)
                    plugins.remove(plugins[0])
                    self.assertEqual(ElementTree.tostring(with_tool), ElementTree.tostring(plain))
                    versions = plain.iterfind("build/plugins/plugin[artifactId='maven-surefire-plugin']/version")
                    self.assertEqual([version.text for version in versions], ["2.22.2"])
                    self.assertEqual([order.text for order in plain.iterfind(".//runOrder")],
                                     ["alphabetical"] * text.count("<runOrder>"))

        stops = [("cannot be read", "<project"), ("its root is <settings>, not <project>", "<settings/>"),
                 *((f"already declares {artifact}", declared.format(artifact)) for artifact in artifacts.values())]
        for reason, text in stops:
            with self.subTest(reason):
                pom.write_text(text, encoding="utf-8")
                with self.assertRaises(SystemExit) as stopped:
                    bench.edit_pom(pom, "Cocounit", "2.22.2")
                for part in ("the root pom.xml", reason, "choose a reference commit"):
                    self.assertIn(part, str(stopped.exception))

        directory = self.folder / "out"
        _, _, _, _, surefire, _, arguments, _, _ = self.run_main(str(directory)).args
        settings = directory / "settings.xml"
        self.assertEqual(surefire, bench.LANG_SUREFIRE)
        self.assertEqual(arguments[arguments.index("-s") + 1], str(settings))
        self.assertEqual(settings.read_text(encoding="utf-8"), "<settings/>\n")
        for option in ("-B", "-Dmaven.test.failure.ignore=true", "-Dsurefire.runOrder=alphabetical",
                       "-Dfailsafe.runOrder=alphabetical"):
            self.assertIn(option, arguments)
        (self.folder / "x.log").write_text("", encoding="utf-8")
        with mock.patch.object(bench, "maven", return_value=(0, 1.0)) as maven:
            for tool in bench.TOOLS:
                bench.build(self.folder, tool, arguments, {}, self.folder / "x.log", frozenset(), "verify")
        self.assertEqual([list(call.args[-len(arguments):]) for call in maven.call_args_list],
                         [arguments] * len(bench.TOOLS))
        self.assertEqual({tool: "verify" in call.args for tool, call in zip(bench.TOOLS, maven.call_args_list)},
                         {tool: tool != "STARTS" for tool in bench.TOOLS})

        *_, facts = self.run_main(str(self.folder / "mirrored"), "--project", "xs2a", java=21).args
        mirror = ElementTree.parse(self.folder / "mirrored" / "settings.xml").find("mirrors/mirror")
        self.assertEqual((mirror.findtext("mirrorOf"), mirror.findtext("url")), ("gitlab-maven", bench.MAVEN_CENTRAL))
        self.assertIn("gitlab-maven", dict(facts)["Maven settings"])

    def test_the_project_and_the_tools_are_chosen_by_options(self):
        every = list(bench.TOOLS)
        for name, arguments, java, project, tools in (
                ("default", [], 8, "commons-lang", every),
                ("xs2a", ["--project", "xs2a"], 21, "xs2a", every),
                ("xs2a-6.10", ["--project", "xs2a-6.10"], 8, "xs2a-6.10", every),
                ("two-tools", ["--tool", "STARTS", "--tool", "Cocounit"], 8, "commons-lang",
                 [bench.NONE, "Cocounit", "STARTS"])):
            with self.subTest(name):
                pinned = bench.PROJECTS[project]
                replayed = self.run_main(str(self.folder / name), *arguments, java=java)
                self.assertEqual(replayed.args[2], pinned.commit)
                self.assertEqual(dict(replayed.args[-1])["Project"], pinned.repository)
                self.assertEqual(replayed.kwargs, {"phase": pinned.phase, "rounds": pinned.rounds, "tools": tools})

        forward = ["--repository", "https://example.com/x.git", "--reference", "a", "--branch", "b"]
        for name, arguments, java, reason in (
                ("a pinned project and a repository", ["--project", "xs2a", *forward], 21, "leave it out"),
                ("an unknown project", ["--project", "nope"], 8, "argument --project: invalid choice: 'nope'"),
                ("an unknown tool", ["--tool", "nope"], 8, "argument --tool: invalid choice: 'nope'"),
                ("JDK 8 for xs2a", ["--project", "xs2a"], 8, "xs2a needs a JDK 21, not Java 8"),
                ("JDK 21 for xs2a-6.10", ["--project", "xs2a-6.10"], 21, "xs2a-6.10 needs a JDK 8, not Java 21")):
            with self.subTest(name), mock.patch.object(bench, "java_version", return_value=java), \
                    mock.patch("sys.stderr", new_callable=io.StringIO) as stderr:
                with self.assertRaises(SystemExit):
                    bench.parse_arguments([str(self.folder / "refused"), "--jdk", str(self.folder), *arguments])
                self.assertIn(reason, stderr.getvalue())

    def test_the_java_8_project_runs_its_integration_tests_and_is_documented(self):
        name = "xs2a-6.10"
        self.assertEqual(bench.PROJECTS[name].phase, "verify")
        sentences = re.split(r"(?<=[.])\s", " ".join(comparison_section().split()))
        self.assertTrue(any(name in sentence and "JDK 8" in sentence for sentence in sentences),
                        f"no sentence names {name} and its JDK 8")

    def test_the_chosen_cocounit_build_is_the_one_measured(self):
        version, dated = "2.2.0-SNAPSHOT", "<lastUpdated>{0}</lastUpdated><updated>{0}</updated>"

        def files(repository):
            return {path.relative_to(repository).as_posix(): path.read_text(encoding="utf-8")
                    for path in repository.rglob("*") if path.is_file()}

        def install(name):
            for artifact, extensions in (("cocounit-parent", ["pom"]), ("cocounit-core", ["pom", "jar"]),
                                         ("cocounit-maven-plugin", ["pom", "jar"])):
                folder = self.folder / name / "pro" / "cyberyon" / "cocounit" / artifact / version
                folder.mkdir(parents=True)
                for extension in extensions:
                    content = name if extension == "jar" else "same in every build"
                    (folder / f"{artifact}-{version}.{extension}").write_text(content, encoding="utf-8")
                (folder / "maven-metadata-local.xml").write_text(dated.format("20260101000000"), encoding="utf-8")
                (folder / "_remote.repositories").write_text("company", encoding="utf-8")
            return self.folder / name

        def run(name, *arguments):
            directory = self.folder / name
            replayed = self.run_main(str(directory), *arguments)
            facts = dict(replayed.args[-1])
            self.assertNotIn(str(self.folder), " ".join(facts.values()))
            options = [option.replace(str(directory), "") for option in replayed.args[6]]
            return facts, options, directory / "repository"

        default, default_options, _ = run("default")
        self.assertRegex(default["Cocounit build"], "^2[.]1[.]1, SHA-256 [0-9a-f]{12}$")
        self.assertIn("<version>2.1.1</version>", self.pom)

        forward = ["--repository", "https://example.com/x.git", "--reference", "a", "--branch", "b"]
        first, second = install("first"), install("second")
        shown = {}
        for name, folder, mode in (("reverse", first, []), ("forward", first, forward), ("other", second, [])):
            with self.subTest(name):
                before = files(folder)
                facts, options, repository = run(name, *mode, "--cocounit", version,
                                                 "--cocounit-repository", str(folder))
                shown[name] = facts["Cocounit build"]
                self.assertRegex(shown[name], "^2[.]2[.]0-SNAPSHOT, SHA-256 [0-9a-f]{12}$")
                self.assertIn(f"<version>{version}</version>", self.pom)
                self.assertEqual(files(repository), {
                    path: dated.format("99991231235959") if path.endswith(".xml") else content
                    for path, content in before.items() if not path.endswith("_remote.repositories")})
                self.assertEqual(files(folder), before)
                self.assertEqual(facts["Tools"], default["Tools"].replace("Cocounit 2.1.1", f"Cocounit {version}"))
                if not mode:
                    self.assertEqual(options, default_options)
        self.assertEqual(shown["reverse"], shown["forward"])
        self.assertNotEqual(shown["reverse"], shown["other"])

        # A company mirror serves the probe too; -pl would break it.
        settings = "--global-settings=/home/me/settings.xml"
        published, options, _ = run("published", "--cocounit", "2.1.0", f"--maven-option={settings}",
                                    "--maven-option=-pl=core")
        self.assertRegex(published["Cocounit build"], "^2[.]1[.]0, SHA-256 [0-9a-f]{12}$")
        self.assertIn("<version>2.1.0</version>", self.pom)
        self.assertEqual((self.probe_command.count(settings), options.count(settings)), (1, 1))
        self.assertNotIn("-pl=core", self.probe_command)
        self.assertTrue(published["Maven options"].endswith("--global-settings=<path> -pl=core"))

        self.assertNotIn("Cocounit build", run("without-cocounit", "--tool", "STARTS")[0])

    def test_the_rounds_are_the_ones_asked_for(self):
        forward = ["--repository", "https://example.com/x.git", "--reference", "a", "--branch", "b"]
        for name, arguments, java, default in (
                ("commons-lang", [], 8, 3), ("digiwf-core", ["--project", "digiwf-core"], 21, 1),
                ("xs2a", ["--project", "xs2a"], 21, 1), ("repository", forward, 8, 1)):
            for asked in (None, 1, 3):
                rounds = asked or default
                with self.subTest(name, asked=asked):
                    replayed = self.run_main(str(self.folder / f"{name}-{asked}"), *arguments,
                                             *([] if asked is None else ["--rounds", str(asked)]), java=java)
                    self.assertEqual(replayed.kwargs["rounds"], rounds)
                    self.assertIn(f"{rounds} round", dict(replayed.args[-1])["Replay"])

        for value in ("0", "-1", "2.5", "x", ""):
            with self.subTest(value), mock.patch("sys.stderr", new_callable=io.StringIO) as stderr, \
                    self.assertRaises(SystemExit) as stopped:
                self.run_main(str(self.folder / "refused"), f"--rounds={value}")
            self.assertEqual(stopped.exception.code, 2)
            self.assertIn("--rounds", stderr.getvalue())
            self.assertFalse((self.folder / "refused").exists())

        # A narrow terminal would cut an option at its hyphen.
        with mock.patch("sys.stdout", new_callable=io.StringIO) as stdout, self.assertRaises(SystemExit), \
                mock.patch.dict(os.environ, COLUMNS="999"):
            bench.parse_arguments(["--help"])
        offered, explained = (set(re.findall(r"--[a-z]+(?:-[a-z]+)*", text))
                              for text in (stdout.getvalue(), comparison_section()))
        self.assertEqual(offered - explained, {"--help"})

    def test_every_forward_round_starts_from_the_recorded_reference(self):
        start = self.commit("start", A="a0", B="b0", ATest="1", BTest="1")
        changes = [(subject, self.commit(subject, **sources), None) for subject, sources in (
            ("one", {"A": "a1"}), ("two", {"A": "syntax error"}), ("three", {"A": "a1", "B": "b1"}),
            ("four", {"B": "b2"}))]

        rows = self.replay(start, changes, rounds=3)

        for tool in bench.TOOLS:
            for number, subject in ((1, "one"), (3, "three"), (4, "four")):
                with self.subTest(tool=tool, change=subject):
                    found = [(row["round"], row["test classes run"]) for row in rows
                             if row["tool"] == tool and row["change"] == subject]
                    self.assertEqual([round_number for round_number, _ in found], ["1", "2", "3"])
                    self.assertEqual(len({ran for _, ran in found}), 1)
                    if tool != bench.NONE:
                        before = [next(build[1] for build in self.maven.builds
                                       if build[0] == f"round-{round_number}-change-{number}-{tool}")
                                  for round_number in (1, 2, 3)]
                        self.assertEqual(before, [before[0]] * 3)
        self.assertEqual([row["tool"] for row in rows if row["change"] == "two"], [bench.NONE])
        self.assertEqual([build[0] for build in self.maven.builds if "change-2" in build[0]],
                         ["untimed-round-1-change-2-without-selection"])

    def test_several_forward_rounds_keep_their_spread_and_their_unstable_classes(self):
        verdict, root = bench.Verdict, frozenset({""})
        every = frozenset({"x.BrokenTest", "x.UnstableTest", "x.KeptTest"})

        def without(seconds, *failed):
            return bench.Build(verdict.EVERY_TEST_CLASS, seconds, None, every, frozenset(failed), root)

        recorded = {bench.NONE: [without(40.0)],
                    "Cocounit": [bench.Build(verdict.EVERY_TEST_CLASS, 50.0, None, every, frozenset(), root)]}
        # The untimed builds take 99 s. x.UnstableTest fails in round 2 only.
        builds = {"ref": recorded, "c1": {
            bench.NONE: [without(99.0, "x.BrokenTest"), without(40.0, "x.BrokenTest"),
                         without(99.0, "x.BrokenTest", "x.UnstableTest"),
                         without(41.0, "x.BrokenTest", "x.UnstableTest"),
                         without(99.0, "x.BrokenTest"), without(42.0, "x.BrokenTest")],
            "Cocounit": [bench.Build(verdict.SELECTED, seconds, None, frozenset({"x.KeptTest"}), frozenset(), root)
                         for seconds in (10.0, 20.0, 30.0)]},
            # Cocounit itself breaks x.BrokenTest here, after its miss in c1.
            "c2": {bench.NONE: [without(40.0)] * 6, "Cocounit": [without(50.0, "x.BrokenTest")] * 3}}
        reaches = ({"x.BrokenTest"}, {"x.BrokenTest"}, {"x.BrokenTest"}, set(), True)

        bench.write_results(self.folder, [], [("one", "c1", None), ("two", "c2", None)], builds,
                            {"c1": reaches, "c2": reaches}, {"c1": "ref", "c2": "c1"}, rounds=3)

        with open(self.folder / "results.csv", encoding="utf-8", newline="") as stream:
            rows = [row for row in csv.DictReader(stream) if row["change"] == "one"]
        text = (self.folder / "results.md").read_text(encoding="utf-8")

        def row_of(start):
            [row] = [line[2:-2].split(" | ") for line in text.splitlines() if line.startswith(start)]
            return row

        self.assertEqual([row["build seconds"] for row in rows if row["tool"] == bench.NONE], ["40.0", "41.0", "42.0"])
        self.assertEqual([(row["round"], row["build seconds"], row["certain misses"], row["apart"])
                          for row in rows if row["tool"] == "Cocounit"],
                         [(str(number), seconds, "x.BrokenTest", "x.UnstableTest")
                          for number, seconds in ((1, "10.0"), (2, "20.0"), (3, "30.0"))])
        self.assertEqual(row_of("| one (c1) | without selection | ")[3:6], ["41.0", "40.0", "42.0"])
        cocounit = row_of("| one (c1) | Cocounit | ")
        self.assertEqual(cocounit[3:6], ["20.0", "10.0", "30.0"])
        self.assertEqual((cocounit[10], cocounit[13]), ("x.BrokenTest", "x.UnstableTest"))

    def test_a_cocounit_build_that_cannot_be_found_stops_the_bench(self):
        version = "2.2.0-SNAPSHOT"
        for name, left_out in (("no-version", None), ("no-core-jar", f"cocounit-core-{version}.jar"),
                               ("no-metadata", "maven-metadata-local.xml")):
            (self.folder / name).mkdir()
            for file in bench.cocounit_files(self.folder / name, version):
                if left_out is not None and file.name != left_out:
                    file.parent.mkdir(parents=True, exist_ok=True)
                    file.write_text("x", encoding="utf-8")
        table = [("a snapshot without a folder", ["--cocounit", version], version),
                 ("a folder without a version", ["--cocounit-repository", str(self.folder / "no-version")],
                  "--cocounit"),
                 ("a folder without the version", ["--cocounit", version, "--cocounit-repository",
                                                   str(self.folder / "no-version")], version),
                 ("a folder without the core jar", ["--cocounit", version, "--cocounit-repository",
                                                    str(self.folder / "no-core-jar")], version),
                 ("a folder without the metadata", ["--cocounit", version, "--cocounit-repository",
                                                    str(self.folder / "no-metadata")], version),
                 *((f"the value {value!r}", [f"--cocounit={value}"], "--cocounit")
                   for value in ("LATEST", "[2.0,3.0)", "../2.1.1", "2.1.1\n", "", "2.2.0-20260101.120000-1")),
                 ("a published version Maven cannot resolve", ["--cocounit", "9.9.9"], "9.9.9")]

        for number, (name, arguments, named) in enumerate(table):
            with self.subTest(name), mock.patch("sys.stderr", new_callable=io.StringIO) as stderr, \
                    self.assertRaises(SystemExit) as stopped:
                self.run_main(str(self.folder / f"refused-{number}"), *arguments)
            self.assertIn(named, f"{stderr.getvalue()}{stopped.exception}")
        self.assertFalse(hasattr(self, "pom"))

    def test_a_change_reaches_any_module_or_is_prepared(self):
        main, test = "core/src/main/java/x/A.java", "core/src/test/java/x/ATest.java"
        for subject, text in (("start", "bug\n"), ("fix", "good\n")):
            for name in (main, test):
                (self.source / name).parent.mkdir(parents=True, exist_ok=True)
                (self.source / name).write_text(text, encoding="utf-8", newline="\n")
            git(self.source, "add", "-A")
            git(self.source, "commit", "-q", "-m", subject)
        tag = git(self.source, "rev-parse", "HEAD")
        patch = f"--- a/{main}\n+++ b/{main}\n@@ -1 +1 @@\n-{{}}\n+prepared\n"
        cases = [("upstream", tag, True), ("patch", patch.format("good"), True)]

        changes = bench.reversed_commits(self.source, tag, cases)

        self.assertEqual([label for label, _, _ in changes], [f"upstream ({tag[:9]})", "patch (prepared change)"])
        for (_, commit, _), text in zip(changes, ("bug", "prepared")):
            self.assertEqual(git(self.source, "diff", "--name-only", tag, commit), main)
            self.assertEqual(git(self.source, "show", f"{commit}:{main}"), text)
        self.assertEqual(bench.reversed_commits(self.source, tag, cases), changes)
        with self.assertRaises(SystemExit) as stopped:
            bench.reversed_commits(self.source, tag, [("stale", patch.format("gone"), True)])
        self.assertIn("git apply failed", str(stopped.exception))

    def test_integration_tests_are_counted_apart_or_not_run(self):
        self.commit("start", A="bug", B="bug", C="1", ATest="integration", BTest="integration", CTest="1")
        fix = self.commit("fix B", B="good")
        changes = bench.reversed_commits(self.source, fix, [("fix", fix, True)])
        self.maven.stopped, self.maven.blind = "ekstazi-maven-plugin", {"cocounit-maven-plugin": "BTest"}

        rows = {row["tool"]: row for row in self.replay(fix, changes, rounds=1, phase="verify")}

        text = (self.folder / "results" / "results.md").read_text(encoding="utf-8")
        [not_run] = [line for line in text.splitlines() if "x.ATest" in line]
        self.assertTrue(not_run.endswith("fails here without selection at the pinned commit: x.ATest"))
        self.assertFalse([tool for tool, row in rows.items() if "x.ATest" in " ".join(row.values())])
        self.assertEqual((rows[bench.NONE]["test classes run"], rows[bench.NONE]["integration test classes run"],
                          rows[bench.NONE]["test classes failed"], rows[bench.NONE]["note"]),
                         ("x.BTest x.CTest", "x.BTest", "x.BTest", ""))
        self.assertEqual({tool: rows[tool]["certain misses"] for tool in ("Cocounit", "STARTS", "OpenClover")},
                         {"Cocounit": "x.BTest", "STARTS": "0", "OpenClover": "0"})

        cells = [line[2:-2].split(" | ") for line in text.splitlines() if line.startswith("| ")]
        tools = {row[0]: (row[1], row[2], row[4], row[6]) for row in cells if len(row) == 7}
        self.assertEqual({tool: tools[tool] for tool in list(bench.TOOLS)[1:]}, {
            "Cocounit": ("selected", "none", "selected", "+0.0"),
            "Ekstazi": ("did not select: build failed (forkMode)", "not available", "not available", "not available"),
            "STARTS": ("selected", "none", "never runs them", "not available"),
            "OpenClover": ("selected", "none", "ran all", "+0.0")})
        self.assertIn("STARTS ends before the integration tests", text)
        counts = {row[1]: row[7:10] for row in cells if row[0].startswith("fix (")}
        self.assertEqual(counts[bench.NONE],
                         ["1 unit, 1 integration", "0 unit, 1 integration", "1 unit, 0 integration"])
        self.assertEqual(counts["OpenClover"],
                         ["0 unit, 1 integration", "0 unit, 1 integration", "0 unit, 0 integration"])

        self.assertEqual([build[0] for build in self.maven.builds if build[0].endswith("case-1-without-selection")],
                         ["round-1-case-1-without-selection", "again-round-1-case-1-without-selection"])
        with open(self.folder / "results" / "results.csv", encoding="utf-8", newline="") as stream:
            self.assertEqual([row["tool"] for row in csv.DictReader(stream)], list(bench.TOOLS))

        (self.folder / "results").rename(self.folder / "every-tool")
        self.replay(fix, changes, rounds=1, phase="verify", tools=[bench.NONE, "Cocounit"])
        text = (self.folder / "results" / "results.md").read_text(encoding="utf-8")
        self.assertEqual([tool for tool in bench.TOOLS if f"| {tool} | not chosen for this run |" in text],
                         ["Ekstazi", "STARTS", "OpenClover"])

    def test_an_unstable_test_class_is_no_certain_miss(self):
        verdict, every = bench.Verdict, frozenset({"x.BrokenTest", "x.UnstableTest"})

        def without(*failed):
            return bench.Build(verdict.EVERY_TEST_CLASS, 1.0, None, every, frozenset(failed), frozenset({""}))

        idle = [bench.Build(verdict.SELECTED, 1.0, None, frozenset(), frozenset(), frozenset({""}))]
        tools = {tool: idle for tool in list(bench.TOOLS)[1:]}
        builds = {"ref": {bench.NONE: [without(), without()], **tools},
                  "c1": {bench.NONE: [without("x.BrokenTest", "x.UnstableTest"), without("x.BrokenTest")], **tools},
                  "c2": {bench.NONE: [without("x.UnstableTest"), without()], **tools}}
        reaches = ({"x.BrokenTest"}, {"x.BrokenTest"}, {"x.BrokenTest"}, set(), True)

        bench.write_results(self.folder, [], [("breaks", "c1", True), ("harmless", "c2", True)], builds,
                            {"c1": reaches, "c2": reaches}, {"c1": "ref", "c2": "ref"}, rounds=1)

        with open(self.folder / "results.csv", encoding="utf-8", newline="") as stream:
            rows = [row for row in csv.DictReader(stream) if row["tool"] != bench.NONE]
        self.assertEqual({(row["change"], row["note"], row["certain misses"], row["apart"]) for row in rows}, {
            ("breaks", "", "x.BrokenTest", "x.UnstableTest"),
            ("harmless", "invalid: no test class fails without selection", "0", "x.UnstableTest")})

    def test_the_commits_are_the_ones_asked_for(self):
        start = self.commit("start", A="bug", ATest="1")
        fix = self.commit("fix A", A="good", ATest="2")
        second = self.commit("second", B="1")
        git(self.source, "checkout", "-q", "-b", "side")
        side = self.commit("side", S="1")
        git(self.source, "checkout", "-q", "main")
        work = self.commit("main work", C="1")
        git(self.source, "merge", "-q", "--no-ff", "-m", "merge", "side")
        merge = git(self.source, "rev-parse", "HEAD")
        head = self.commit("last", D="1")
        git(self.folder, "clone", "-q", str(self.source), "clone")
        source = self.folder / "clone"

        for reference, branch, reason in (
                ("0" * 40, "main", "unknown commit"), (side, "main", "not on the first-parent line"),
                (start, "nope", "unknown branch"), (head, "main", "already the head"),
                ("--all", "main", "not a name of a commit or a branch"),
                (start, "--all", "not a name of a commit or a branch")):
            with self.subTest(reference=reference, branch=branch):
                with self.assertRaises(SystemExit) as stopped:
                    bench.first_parent_commits(source, reference, branch)
                self.assertIn(reason, str(stopped.exception))

        reference, changes = bench.first_parent_commits(source, start, "main")
        self.assertEqual(reference, start)
        self.assertEqual(changes, [("fix A", fix, None), ("second", second, None), ("main work", work, None),
                                   ("merge", merge, None), ("last", head, None)])

        [(label, reversed_commit, must_fail)] = bench.reversed_commits(source, head, [("fix", fix, True)])
        self.assertEqual((label, must_fail), (f"fix ({fix[:9]})", True))
        self.assertEqual(git(source, "show", "--no-patch", "--format=%at %ct", reversed_commit), "0 0")
        self.assertEqual(git(source, "diff", "--name-only", head, reversed_commit).splitlines(), [main_file("A")])
        self.assertEqual(git(source, "show", f"{reversed_commit}:{main_file('A')}"), "bug")
        self.assertEqual(git(source, "show", f"{reversed_commit}:{test_file('A')}"), "2")

    def test_a_forward_replay_survives_a_commit_that_does_not_build(self):
        start = self.commit("start", A="a0", B="b0", ATest="1", BTest="1")
        changes = [(subject, self.commit(subject, **sources), None) for subject, sources in (
            ("one", {"A": "a1"}), ("two", {"A": "syntax error"}), ("three", {"A": "a1", "B": "b1"}))]

        rows = self.replay(start, changes, rounds=1)

        for tool in list(bench.TOOLS)[1:]:
            with self.subTest(tool=tool):
                self.assertEqual([row["change"] for row in rows if row["tool"] == tool], ["one", "three"])
                [three] = [row for row in rows if row["tool"] == tool and row["change"] == "three"]
                self.assertEqual((three["test classes run"], three["dependent"]), ("x.BTest", "x.BTest"))
                [(_, before, _, _)] = [build for build in self.maven.builds
                                       if build[0] == f"round-1-change-3-{tool}"]
                self.assertIn("state.json", before)
        self.assertEqual([row["change"] for row in rows if row["tool"] == bench.NONE], ["one", "two", "three"])
        [broken] = [row for row in rows if row["change"] == "two"]
        self.assertEqual(broken["note"], "does not build without selection, skipped for every tool")
        self.assertEqual([build[0] for build in self.maven.builds if "change-2" in build[0]],
                         ["untimed-round-1-change-2-without-selection"])
        self.assertIn(changes[-1][1], (self.folder / "results" / "results.md").read_text(encoding="utf-8"))

        bad = self.commit("bad reference", A="syntax error")
        after = self.commit("after", A="a1")
        (self.folder / "results").rename(self.folder / "first")
        self.maven.builds.clear()
        with self.assertRaises(SystemExit) as stopped:
            self.replay(bad, [("after", after, None)])
        for part in (bad, "does not build without selection", "warm-up-without-selection.log", "another reference"):
            self.assertIn(part, str(stopped.exception))
        self.assertEqual([build[0] for build in self.maven.builds], ["warm-up-without-selection"])

    def test_a_tool_in_a_profile_maven_leaves_inactive_is_measured(self):
        """Maven's answer is the same with no activation and with `-P!` on `activeByDefault`."""
        for name, executions in (("no execution", ""), ("bound goal", BOUND)):
            with self.subTest(name):
                start = self.commit(f"start {name}", pom=profiled(executions), A="a0", ATest="1")
                change = self.commit(f"change {name}", pom=profiled(executions), A="a1")

                rows = self.replay(start, [("one", change, None)], rounds=1, tools=(bench.NONE, "Cocounit"),
                                   arguments=["-P!cocounit"])

                self.assertEqual([row["change"] for row in rows if row["tool"] == "Cocounit"], ["one"])
                # Maven is asked under the run's options.
                self.assertIn("-P!cocounit", self.maven.commands["warm-up-active-profiles"][0])
                project = ElementTree.parse(self.folder / "results" / "builds" / "Cocounit" / "pom.xml").getroot()
                self.assertEqual(project.findtext("build/plugins/plugin/artifactId"), "cocounit-maven-plugin")
                self.assertEqual(project.findtext("profiles/profile/id"), "cocounit")
                (self.folder / "results").rename(self.folder / f"inactive-{name.replace(' ', '-')}")

    def test_a_tool_in_a_profile_maven_activates_stops_the_bench_naming_it(self):
        """Maven's answer is the same under `-P`, `activeByDefault` and a `-D` trigger."""
        self.maven.active_profiles = {"cocounit"}
        start = self.commit("start", A="a0", ATest="1")
        on = self.commit("profile on", pom=profiled(), A="a1")
        after = self.commit("after", pom=profiled(), A="a2")
        bound = self.commit("bound", pom=profiled(BOUND), A="a3")
        # Nothing of the commit that turns the profile on is built.
        for name, reference, change, built in (
                ("reference, no execution", on, after, []), ("reference, bound goal", bound, after, []),
                ("later commit", start, on, ["warm-up-without-selection", "warm-up-Cocounit",
                                             "first-run-without-selection", "first-run-Cocounit"])):
            with self.subTest(name):
                self.maven.builds.clear()
                with self.assertRaises(SystemExit) as stopped:
                    self.replay(reference, [("one", change, None)], rounds=1, tools=(bench.NONE, "Cocounit"))

                for part in ("pom.xml", "already declares cocounit-maven-plugin in the profile cocounit,",
                             "'--maven-option=-P!cocounit'", "choose a reference commit"):
                    self.assertIn(part, str(stopped.exception))
                self.assertEqual([build[0] for build in self.maven.builds], built)
                (self.folder / "results").rename(self.folder / f"active-{name.replace(' ', '-').replace(',', '')}")

    def test_a_tool_in_a_profile_without_id_is_refused_under_maven_s_name_default(self):
        self.maven.active_profiles = {"default"}
        (self.folder / "pom.xml").write_text(profiled().replace("<id>cocounit</id>", ""), encoding="utf-8")

        with mock.patch.object(bench, "run", self.maven), self.assertRaises(SystemExit) as stopped:
            bench.refuse_active_tools(self.folder, [], {}, self.folder / "active-profiles.log")

        self.assertIn("in the profile default,", str(stopped.exception))

    def test_a_profile_id_holding_a_comma_gets_no_remedy_maven_would_split(self):
        self.maven.active_profiles = {"x,y"}
        (self.folder / "pom.xml").write_text(profiled().replace("<id>cocounit</id>", "<id>x,y</id>"),
                                             encoding="utf-8")

        with mock.patch.object(bench, "run", self.maven), self.assertRaises(SystemExit) as stopped:
            bench.refuse_active_tools(self.folder, [], {}, self.folder / "active-profiles.log")

        self.assertIn("in the profile x,y,", str(stopped.exception))
        self.assertIn("-P cannot name a profile whose id holds a comma", str(stopped.exception))
        self.assertNotIn("-P!", str(stopped.exception))

    def test_a_refusal_names_no_file_the_cleanup_deletes(self):
        start = self.commit("start", pom=profiled(), A="a0", ATest="1")
        change = self.commit("change", pom=profiled(), A="a1")
        clones = str(self.folder / "results" / "warm-up")
        for name, active, answers in (("active profile", {"cocounit"}, True), ("no answer", set(), False)):
            with self.subTest(name):
                self.maven.active_profiles, self.maven.answers_profiles = active, answers

                with self.assertRaises(SystemExit) as stopped:
                    self.replay(start, [("one", change, None)], rounds=1, tools=(bench.NONE, "Cocounit"))

                self.assertIn("root pom.xml", str(stopped.exception))
                self.assertNotIn(clones, str(stopped.exception))
                (self.folder / "results").rename(self.folder / name.replace(" ", "-"))

        with self.subTest("missing"), self.assertRaises(SystemExit) as stopped:
            bench.edit_pom(self.folder / "missing" / "pom.xml", "Cocounit", None)
        self.assertIn("the root pom.xml cannot be read", str(stopped.exception))
        self.assertNotIn(str(self.folder), str(stopped.exception))

    def test_a_tool_in_a_profile_stops_the_bench_when_maven_cannot_say_if_it_is_active(self):
        self.maven.answers_profiles = False
        start = self.commit("start", pom=profiled(), A="a0", ATest="1")
        change = self.commit("change", pom=profiled(), A="a1")

        with self.assertRaises(SystemExit) as stopped:
            self.replay(start, [("one", change, None)], rounds=1, tools=(bench.NONE, "Cocounit"))

        for part in ("Maven cannot say which of its profiles are active", "warm-up-active-profiles.log",
                     "maven-help-plugin:3.5.1, make that plugin reachable"):
            self.assertIn(part, str(stopped.exception))
        self.assertEqual(self.maven.builds, [])

    def test_a_tool_outside_any_profile_stops_the_bench_before_any_build(self):
        plugins = "<plugins><plugin><artifactId>cocounit-maven-plugin</artifactId></plugin></plugins>"
        pom, managed = self.folder / "pom.xml", f"<pluginManagement>{plugins}</pluginManagement>"
        for name, text in (
                ("pluginManagement", f"<project><build>{managed}</build></project>"),
                ("build/plugins beside a profile", profiled().replace("<profiles>", f"<build>{plugins}</build>"
                                                                                    "<profiles>")),
                ("reporting", f"<project><reporting>{plugins}</reporting></project>")):
            with self.subTest(name):
                pom.write_text(text, encoding="utf-8")

                with self.assertRaises(SystemExit) as stopped:
                    bench.edit_pom(pom, "Cocounit", None)

                self.assertIn("already declares cocounit-maven-plugin", str(stopped.exception))
                self.assertNotIn("in the profile", str(stopped.exception))

    def test_each_test_class_is_judged_once(self):
        a, b, tests, source = "x.ATest", "x.BTest", {"x.ATest", "x.BTest"}, "target/test-classes/x/ATest.java"
        verdict = bench.Verdict
        inner = "target/test-classes/x/ATest$Inner.class"
        nested = {"target/test-classes/x/ATest.class": ("d1", source, frozenset({1})),
                  inner: ("d2", source, frozenset({2}))}
        nested_changed = {**nested, inner: ("d3", source, frozenset({2}))}
        comment = {"src/test/java/x/ATest.java": [(1, 1, 1, 1)]}
        without_tool = bench.Build(verdict.EVERY_TEST_CLASS, 1.0, None, frozenset(tests), frozenset(), frozenset())
        with_tool = bench.Build(verdict.SELECTED, 1.0, None, frozenset({b}), frozenset({a}), frozenset())
        # Case, test classes the tool ran, failing without selection, failing before, apart, what the change
        # reaches (dependent, through changed code, on changed lines, new or changed, observable), expected levels.
        table = [
            ("failing", {b}, {a}, set(), set(), ({a}, {a}, {a}, set(), True),
             {"dependent": {a}, "needless": {b}, "certain": {a}}),
            ("on changed lines", {b}, set(), set(), set(), ({a}, {a}, {a}, set(), True),
             {"dependent": {a}, "needless": {b}, "suspected": {a}}),
            ("in the file only", {b}, set(), set(), set(), ({a}, {a}, set(), set(), True),
             {"dependent": {a}, "needless": {b}, "gap": {a}}),
            ("elsewhere but run", {a, b}, set(), set(), set(), ({b}, {b}, {b}, set(), True),
             {"dependent": {b}, "needless": {a}}),
            ("failing before", {b}, set(), {a}, set(), ({a}, {a}, {a}, set(), True),
             {"dependent": {a}, "needless": {b}, "apart": {a}}),
            ("unstable", {b}, set(), set(), {a}, ({a}, {a}, {a}, set(), True),
             {"dependent": {a}, "needless": {b}, "apart": {a}}),
            ("failing with the tool only", {b}, set(), set(),
             bench.without_tool_failures({bench.NONE: [without_tool]}, with_tool), ({a}, {a}, {a}, set(), True),
             {"dependent": {a}, "needless": {b}, "apart": {a}}),
            ("new test class", {b}, set(), set(), set(), ({a}, set(), set(), {a}, True),
             {"dependent": {a}, "needless": {b}, "suspected": {a}}),
            ("test class changed in a nested class", {b}, set(), set(), set(),
             bench.exposure(nested, nested_changed, {}, {}, tests),
             {"dependent": {a}, "needless": {b}, "suspected": {a}}),
            ("test class changed in a comment", {b}, set(), set(), set(),
             bench.exposure(nested, nested, comment, {}, tests), {"needless": {b}}),
        ]

        for name, ran, failing, before, apart, reached, expected in table:
            with self.subTest(name):
                build = bench.Build(verdict.SELECTED, 1.0, None, frozenset(ran), frozenset(), frozenset())
                without = [bench.Build(verdict.EVERY_TEST_CLASS, 1.0, None, frozenset(tests), frozenset(failing),
                                       frozenset())] * 2
                earlier = [bench.Build(verdict.EVERY_TEST_CLASS, 1.0, None, frozenset(tests), frozenset(before),
                                       frozenset())]
                levels = bench.judge(build, without, earlier, apart, reached)
                self.assertEqual({level: set(found) for level, found in levels.items() if found}, expected)

    def test_an_unseen_change_is_never_zero(self):
        a, b, source, file = "x.ATest", "x.BTest", "target/classes/x/A.java", "target/classes/x/A.class"
        base, base_source, sub, sub_source = ("target/test-classes/x/BaseTest.class", "target/test-classes/x/BaseTest.java",
                                              "target/test-classes/x/SubTest.class", "target/test-classes/x/SubTest.java")
        verdict = bench.Verdict
        unchanged, changed = {file: ("d1", source, frozenset({1}))}, {file: ("d2", source, frozenset({1}))}
        added = {file: ("d2", source, frozenset({1, 2}))}
        seen = {a: {source: {1}}}
        shared = bench.lines_by_test_class([(a, False, 5000.0), (b, False, 5001.0)],
                                           [(0, {}), (1000, {source: {1}})])
        self.assertIsNone(shared)
        code = {"src/main/java/x/A.java": [(2, 0, 2, 1)]}
        line = {"src/main/java/x/A.java": [(1, 1, 1, 1)]}
        both = {a, b}
        unseen = ("not observable", "not observable")
        table = [
            # case, old state, new state, change, trace, test classes, test classes run, suspected, needlessly run
            ("added code", unchanged, added, code, seen, both, {a}, *unseen),
            ("a resource", unchanged, unchanged, {"src/main/resources/x.properties": [(1, 1, 1, 1)]}, seen, both,
             {a}, *unseen),
            ("a pom.xml", unchanged, unchanged, {"pom.xml": [(1, 1, 1, 1)]}, seen, both, {a}, *unseen),
            ("an inlined constant", unchanged, changed, {"src/main/java/x/A.java": [(3, 1, 3, 1)]}, seen, both,
             {a}, *unseen),
            ("a failed trace", unchanged, changed, line, None, both, {a}, *unseen),
            ("a shared JVM session", unchanged, changed, line, shared, both, {a}, *unseen),
            ("added code beside a new test class not run", unchanged,
             {**added, "target/test-classes/x/BTest.class": ("t1", "target/test-classes/x/BTest.java", frozenset({1}))},
             code, seen, both, {a}, "not observable; seen: x.BTest", "not observable"),
            ("a test method added to an inherited test class",
             {base: ("d1", base_source, frozenset({1})), sub: ("s", sub_source, frozenset({1}))},
             {base: ("d2", base_source, frozenset({1, 2})), sub: ("s", sub_source, frozenset({1}))},
             {"src/test/java/x/BaseTest.java": [(2, 0, 2, 1)]},
             {"x.BaseTest": {base_source: {1}}, "x.SubTest": {base_source: {1}}},
             {"x.BaseTest", "x.SubTest"}, {"x.BaseTest", "x.SubTest"}, *unseen),
            ("identical digests, shifted lines", {file: ("d1", source, frozenset({3}))},
             {file: ("d1", source, frozenset({5}))}, {"src/main/java/x/A.java": [(1, 0, 1, 2)]}, seen, both, {a},
             "0", "0"),
            ("a changed README", unchanged, unchanged, {"README.md": [(1, 1, 1, 1)]}, seen, both, set(), "0", "0"),
        ]

        for name, old, new, change, traced, tests, ran, suspected, needless in table:
            with self.subTest(name):
                reached = bench.exposure(old, new, change, traced, tests)
                build = bench.Build(verdict.SELECTED, 1.0, None, frozenset(ran), frozenset(), frozenset())
                without = bench.Build(verdict.EVERY_TEST_CLASS, 1.0, None, frozenset(tests), frozenset(), frozenset())
                levels = bench.judge(build, [without], [without], set(), reached)
                cells = bench.levels_cells([(build, levels)], reached)
                self.assertEqual((cells[4], cells[2]), (suspected, needless))

    def test_reports_and_trace_are_read_per_test_class(self):
        modules = self.folder / "modules"
        for module, name, tests, errors, failures, written in (
                ("core", "x.PassTest", 1, 0, 0, 2500), ("core", "x.FailTest", 1, 0, 1, 3500),
                ("web", "x.ErrorTest", 1, 1, 0, 4500), ("web", "x.EmptyTest", 0, 0, 0, 4700)):
            report = modules / module / "target" / "surefire-reports" / f"TEST-{name}.xml"
            report.parent.mkdir(parents=True, exist_ok=True)
            report.write_text(f'<testsuite name="{name}" tests="{tests}" errors="{errors}" failures="{failures}"/>',
                              encoding="utf-8")
            os.utime(report, (written, written))
        text = "\n".join([
            "class\tcore/target/classes/x/Util.class\tdigest-1",
            "code\tcore/target/classes/x/Util.class\tUtil.java\t1,2,3",
            "session\t1000000", "ran\tcore/target/classes/x/Maven.class\tMaven.java\t7",
            "session\t2000000", "ran\tcore/target/classes/x/Util.class\tUtil.java\t1",
            "session\t3000000", "ran\tcore/target/classes/x/Util.class\tUtil.java\t2",
            "session\t3200000", "ran\tcore/target/classes/x/Util.class\tUtil.java\t3",
            "ran\tcore/target/classes/x/Child.class\tChild.java\t9",
            "session\t4000000", "ran\tweb/target/classes/x/Web.class\tWeb.java\t5"])

        reports = bench.read_reports(modules)
        classes, sessions = bench.parse_probe(text)

        self.assertEqual({(name, failed) for name, failed, _ in reports},
                         {("core/x.PassTest", False), ("core/x.FailTest", True), ("web/x.ErrorTest", True)})
        self.assertEqual(classes, {"core/target/classes/x/Util.class": (
            "digest-1", "core/target/classes/x/Util.java", frozenset({1, 2, 3}))})
        self.assertEqual(bench.lines_by_test_class(reports, sessions), {
            "core/x.PassTest": {"core/target/classes/x/Util.java": {1}},
            "core/x.FailTest": {"core/target/classes/x/Util.java": {2, 3}, "core/target/classes/x/Child.java": {9}},
            "web/x.ErrorTest": {"web/target/classes/x/Web.java": {5}}})

    def test_a_tool_that_does_not_select_is_explained(self):
        verdict = bench.Verdict
        expected = frozenset({"m1/x.ATest", "m2/x.BTest", "m3/x.CTest", "m3/x.DTest"})
        first = bench.Build(verdict.EVERY_TEST_CLASS, 1.0, None, expected, frozenset(), frozenset({"m2", "m3"}))
        skipping = expected - {"m3/x.DTest"}
        periodic = "[INFO] Clover: a full run, so as to increase the accuracy of subsequent optimized runs"
        failed = "[ERROR] Failed to execute goal org.example:thing:1:run (x) on project two: boom"
        # Case, tool, exit code, other log lines, artifacts whose goal line is logged, test classes run, verdict,
        # failed goal, (reason, modules not reached, modules reached where nothing was skipped), selection time.
        table = [
            ("a class skipped", "Cocounit", 0, ["[INFO] Cocounit: checksums computed in 12 ms"], ("two", "three"),
             skipping, verdict.SELECTED, "", ("selected", {"m1"}, {"m2"}), "not available"),
            ("all run", "Cocounit", 0, [], ("two", "three"), expected, verdict.EVERY_TEST_CLASS, "",
             ("did not select: ran every test class", {"m1"}, set()), "not available"),
            ("a failed goal", "Cocounit", 1, [failed], ("two", "three"), set(), verdict.FAILED,
             "org.example:thing:1:run",
             ("did not select: build failed (org.example:thing:1:run)", {"m1"}, set()), "not available"),
            ("a stopped JVM and exit 0", "Cocounit", 0, ["[ERROR] SurefireBooterForkException: The forked VM"],
             ("two", "three"), set(), verdict.FAILED, "a test JVM stopped",
             ("did not select: build failed (a test JVM stopped)", {"m1"}, set()), "not available"),
            ("a periodic full run", "OpenClover", 0, [periodic], ("two", "three"), expected,
             verdict.PERIODIC_FULL_RUN, "", ("did not select: only periodic full runs", {"m1"}, set()),
             "not available"),
            ("no test snapshot file", "OpenClover", 0, ["[INFO] Clover: no test snapshot file found"],
             ("two", "three"), expected, verdict.EVERY_TEST_CLASS, "",
             ("did not select: ran every test class", {"m1"}, set()), "not available"),
            ("STARTS times", "STARTS", 0, ["[INFO] COMPUTING CHANGES: 6,104", "[INFO] COMPUTING CHANGES: 6.104"],
             ("two", "three"), skipping, verdict.SELECTED, "", ("selected", {"m1"}, {"m2"}), "12.208"),
        ]

        for number, (name, tool, code, lines, artifacts, ran, outcome, goal, reason, selection) in enumerate(table):
            with self.subTest(name):
                directory = self.folder / f"case-{number}"
                for index, artifact in enumerate(("one", "two", "three"), 1):
                    (directory / f"m{index}").mkdir(parents=True)
                    (directory / f"m{index}" / "pom.xml").write_text(
                        f"<project><artifactId>{artifact}</artifactId></project>", encoding="utf-8")
                for test_class in ran:
                    module, class_name = test_class.split("/")
                    report = directory / module / "target" / "surefire-reports" / f"TEST-{class_name}.xml"
                    report.parent.mkdir(parents=True, exist_ok=True)
                    report.write_text(f'<testsuite name="{class_name}" tests="1" errors="0" failures="0"/>',
                                      encoding="utf-8")
                log = directory / "build.log"
                log.write_text("\n".join([*(f"[INFO] --- {bench.TOOLS[tool][2]} (bench) @ {artifact} ---"
                                            for artifact in artifacts), *lines]), encoding="utf-8")
                with mock.patch.object(bench, "maven", return_value=(code, 2.0)), \
                        mock.patch.object(bench, "delete_reports"):
                    build = bench.build(directory, tool, [], {}, log, expected)
                self.assertEqual((build.verdict, build.failed_goal), (outcome, goal))
                self.assertEqual(bench.seconds_text(build.selection_seconds, 3), selection)
                self.assertEqual(bench.explain((first, expected), [(build, expected)]), reason)

    def test_the_result_files_can_be_read_alone(self):
        *_, facts = self.run_main(str(self.folder / "out"), "--repository", str(self.source), "--reference", "ref",
                                  "--branch", "main", "--maven-option=-Dkey=/home/me/x", "--maven-option=-Pfast").args
        shown = dict(facts)
        self.assertEqual((shown["Project"], shown["Maven options"], shown["Maven"], shown["Java"]),
                         ("not shown (local path or other address)", "-Dkey=<path> -Pfast", "3.9.16",
                          "1.8.0_382, Temurin"))
        self.assertIn("processors", shown["Machine"])
        for value in shown.values():
            self.assertNotIn("/home/me", value)
            self.assertNotIn(str(self.source), value)

        verdict, both, root = bench.Verdict, frozenset({"x.ATest", "x.BTest"}), frozenset({""})
        recorded = {tool: [bench.Build(verdict.EVERY_TEST_CLASS, seconds, None, both, frozenset(), root)]
                    for tool, seconds in zip(bench.TOOLS, (40.0, 50.0, 44.0, 45.5))}
        recorded["OpenClover"] = [bench.Build(verdict.FAILED, 120.0, None, frozenset(), frozenset(), frozenset(),
                                              "clover:5.1.1:setup")]
        reaches = ({"x.ATest"}, {"x.ATest"}, {"x.ATest"}, set(), True)
        reverse, forward = self.folder / "reverse", self.folder / "forward"
        reverse.mkdir()
        forward.mkdir()
        skipped = frozenset({"x.BTest"})
        builds = {"ref": recorded, "c1": {
            bench.NONE: [bench.Build(verdict.EVERY_TEST_CLASS, seconds, None, both, frozenset({"x.ATest"}), root)
                         for seconds in (40.0, 41.0, 42.0)],
            "Cocounit": [bench.Build(verdict.SELECTED, 10.0, None, skipped, frozenset(), root),
                         bench.Build(verdict.FAILED, 99.0, None, frozenset(), frozenset(), frozenset(),
                                     "cocounit:2.1.1:select"),
                         bench.Build(verdict.SELECTED, 30.0, None, skipped, frozenset(), root)],
            "Ekstazi": [bench.Build(verdict.SELECTED, 5.0, None, skipped, frozenset(), root)] * 3,
            "STARTS": [bench.Build(verdict.SELECTED, 6.0, selection, skipped, frozenset(), root)
                       for selection in (1.5, 2.5, 3.5)],
            "OpenClover": [bench.Build(verdict.FAILED, 55.0, None, frozenset(), frozenset(), frozenset(),
                                       "clover:5.1.1:setup")] * 3}}
        bench.write_results(reverse, [("Replay", "reverse")], [("fix one", "c1", True)], builds, {"c1": reaches},
                            {"c1": "ref"})
        one = [bench.Build(verdict.SELECTED, 5.0, None, frozenset({"x.ATest"}), frozenset(), root)]
        later = {"ref": recorded, "c2": {bench.NONE: [bench.Build(verdict.EVERY_TEST_CLASS, 40.0, None, both,
                                                                    frozenset(), root)] * 2,
                                         **{tool: one for tool in list(bench.TOOLS)[1:]}}}
        bench.write_results(forward, facts, [("fix | pipe", "c2", None)], later, {"c2": reaches}, {"c2": "ref"})

        texts = {name: (folder / "results.md").read_text(encoding="utf-8")
                 for name, folder in (("reverse", reverse), ("forward", forward))}
        with open(reverse / "results.csv", encoding="utf-8", newline="") as stream:
            rows = list(csv.DictReader(stream))
        self.assertEqual([(row["build seconds"], row["outcome"]) for row in rows if row["tool"] == "Cocounit"],
                         [("10.0", "selected"), ("99.0", "build failed (cocounit:2.1.1:select)"),
                          ("30.0", "selected")])
        with open(forward / "results.csv", encoding="utf-8", newline="") as stream:
            self.assertEqual({row["change"] for row in csv.DictReader(stream)}, {"fix | pipe"})

        def row_of(text, start):
            [row] = [line[2:-2].split(" | ") for line in text.splitlines() if line.startswith(start)]
            return row

        median = row_of(texts["reverse"], "| fix one | Cocounit | ")
        self.assertEqual(median[3:6], ["20.0", "10.0", "30.0"])
        self.assertIn("build failed (cocounit:2.1.1:select) (1 of 3)", median[2])
        self.assertEqual(row_of(texts["reverse"], "| STARTS | ")[4:],
                         ["none run without selection", "45.5", "+5.5"])
        self.assertEqual(row_of(texts["reverse"], "| fix one | STARTS | ")[6], "2.500")
        self.assertEqual(row_of(texts["reverse"], "| Cocounit | ")[4:],
                         ["none run without selection", "50.0", "+10.0"])
        self.assertEqual(row_of(texts["reverse"], "| OpenClover | ")[4:],
                         ["none run without selection", "120.0, build failed (clover:5.1.1:setup)", "not available"])
        self.assertTrue(row_of(texts["forward"], "| fix &#124; pipe (c2) | Cocounit | "))
        for name, text in texts.items():
            with self.subTest(name):
                for sentence in ("A person must read it", "never ranks a tool", "First-run overhead (s)",
                                 "Median (s) | Minimum (s) | Maximum (s)",
                                 "The bench adds the test classes that are themselves new or changed"):
                    self.assertIn(sentence, text)
                for sentence in ("STARTS ends before the integration tests", "Integration test classes not run"):
                    self.assertNotIn(sentence, text)
                self.assertNotIn("/home", text)
                self.assertNotIn(str(self.folder), text)
                for block in text.split("\n\n"):
                    lines = block.splitlines()
                    if lines and lines[0].startswith("| "):
                        self.assertEqual({line.count("|") for line in lines}, {len(lines[0].split(" | ")) + 1})
        for sentence in ("Build times are a single measure", "alphabetical order unless a module's POM sets its own",
                         "That is a weak proof"):
            self.assertIn(sentence, texts["forward"])
            self.assertNotIn(sentence, texts["reverse"])
        self.assertIn("is an upstream change taken out", texts["reverse"])
        self.assertNotIn("is an upstream change taken out", texts["forward"])
        self.assertNotIn("| Test order |", texts["forward"])

    def test_unusable_arguments_are_refused(self):
        full = self.folder / "full"
        full.mkdir()
        (full / "earlier.md").write_text("old", encoding="utf-8")
        outside, inside = self.folder / "outside", bench.ROOT / "bench-results"
        jdk = ["--jdk", str(self.folder)]
        project = ["--repository", "https://example.com/x.git", "--reference", "a", "--branch", "b"]
        table = (
            ("inside the checkout", inside, [], 8, "is inside the checkout"),
            ("a space", self.folder / "with space", [], 8, "holds a space"),
            ("a comma", self.folder / "a,b", [], 8, "split on a comma"),
            ("not empty", full, [], 8, "is not an empty folder"),
            ("reference alone", outside, ["--reference", "a"], 8, "go together"),
            ("Java 21 in the reverse replay", outside, [], 21, "commons-lang needs a JDK 8, not Java 21"),
            ("a password", outside, [*project[:1], "https://user:secret@example.com/x.git", *project[2:]], 8,
             "holds credentials"))

        for name, directory, arguments, java, reason in table:
            with self.subTest(name):
                with mock.patch.object(bench, "java_version", return_value=java), \
                        mock.patch("sys.stderr", new_callable=io.StringIO) as stderr, \
                        self.assertRaises(SystemExit) as stopped:
                    bench.parse_arguments([str(directory), *jdk, *arguments])
                self.assertEqual(stopped.exception.code, 2)
                self.assertIn(reason, stderr.getvalue())
                self.assertNotIn("secret", stderr.getvalue())
        self.assertFalse(outside.exists())
        self.assertFalse(inside.exists())
        self.assertFalse((self.folder / "with space").exists())
        self.assertEqual([path.name for path in full.iterdir()], ["earlier.md"])

        with mock.patch.object(bench, "java_version", return_value=21):
            options = bench.parse_arguments([str(outside), *jdk, *project])
        self.assertEqual(options.java, 21)
        self.assertEqual(bench.build_environment(options.jdk, options.java)["JAVA_TOOL_OPTIONS"],
                         "-Djdk.attach.allowAttachSelf=true -Djava.security.manager=allow")
        self.assertFalse(outside.exists())

        chosen = bench.ROOT / "bench" / "target" / "chosen"
        with mock.patch.object(bench, "java_version", return_value=8):
            self.assertEqual(bench.parse_arguments([str(chosen), *jdk]).directory, chosen)
        self.assertFalse(chosen.exists())

    def test_without_a_folder_the_bench_works_in_a_dated_ignored_folder(self):
        clock = mock.Mock(return_value=datetime.datetime(2026, 12, 15, 9, 30, 5))
        with mock.patch.object(bench, "java_version", return_value=8), mock.patch.dict(sys.modules, winreg=None):
            directory = bench.parse_arguments(["--jdk", str(self.folder)], now=clock).directory
        self.assertEqual(directory, bench.ROOT / "bench" / "target" / "commons-lang-20261215-093005")
        self.assertFalse(directory.exists())
        self.assertEqual(subprocess.run(["git", "-C", str(bench.ROOT), "check-ignore", "-q", str(directory)])
                         .returncode, 0)

        with mock.patch.object(bench, "ROOT", self.folder / "with space"), \
                mock.patch.dict(sys.modules, winreg=None), \
                mock.patch("sys.stderr", new_callable=io.StringIO) as stderr, \
                self.assertRaises(SystemExit) as stopped:
            bench.parse_arguments(["--jdk", str(self.folder)], now=clock)
        self.assertEqual(stopped.exception.code, 2)
        self.assertIn("holds a space", stderr.getvalue())
        self.assertIn("name a folder", stderr.getvalue())

    def test_with_long_paths_off_the_default_work_folder_is_refused(self):
        def registry(**functions):
            return types.SimpleNamespace(**{"HKEY_LOCAL_MACHINE": "HKLM",
                                            "OpenKey": lambda *_: contextlib.nullcontext(), **functions})

        off = registry(QueryValueEx=lambda *_: (0, 4))
        clock = mock.Mock(return_value=datetime.datetime(2026, 12, 15, 9, 30, 5))
        default = bench.ROOT / "bench" / "target" / "commons-lang-20261215-093005"
        chosen = self.folder / "chosen"
        jdk = ["--jdk", str(self.folder)]
        refused = (("off", off), ("missing value", registry(QueryValueEx=mock.Mock(side_effect=FileNotFoundError))),
                   ("unreadable key", registry(OpenKey=mock.Mock(side_effect=PermissionError))))
        accepted = (("on", registry(QueryValueEx=lambda *_: (1, 4)), [], default),
                    ("not Windows", None, [], default),
                    ("off with a folder given", off, [str(chosen)], chosen))

        for name, winreg in refused:
            with self.subTest(name):
                with mock.patch.object(bench, "java_version", return_value=8), \
                        mock.patch.dict(sys.modules, winreg=winreg), \
                        mock.patch("sys.stderr", new_callable=io.StringIO) as stderr, \
                        self.assertRaises(SystemExit) as stopped:
                    bench.parse_arguments(jdk, now=clock)
                self.assertEqual(stopped.exception.code, 2)
                for words in ("LongPathsEnabled", "260", "reference build", "administrator", "directory",
                              "drive root"):
                    self.assertIn(words, stderr.getvalue())
                self.assertFalse(default.exists())
        for name, winreg, folder, expected in accepted:
            with self.subTest(name):
                with mock.patch.object(bench, "java_version", return_value=8), \
                        mock.patch.dict(sys.modules, winreg=winreg):
                    self.assertEqual(bench.parse_arguments([*folder, *jdk], now=clock).directory, expected)
                self.assertFalse(expected.exists())

    def test_every_maven_build_runs_from_its_own_folder(self):
        with mock.patch.dict(os.environ, MAVEN_BASEDIR=str(self.folder / "elsewhere")):
            environment = bench.build_environment(self.folder, 8)
        self.assertNotIn("MAVEN_BASEDIR", environment)

        folders = [self.folder / "source", self.folder / "probe"]
        with mock.patch.object(bench, "run", return_value=(0, 1.0)) as run:
            for folder in folders:
                bench.maven(folder, self.folder / f"{folder.name}.log", environment, "-v")
        self.assertEqual([call.args[3]["MAVEN_BASEDIR"] for call in run.call_args_list], list(map(str, folders)))

    def test_the_cleanup_keeps_the_results_and_names_what_it_cannot_delete(self):
        work = self.folder / "work"
        for name in ("results.md", "results.csv", "probe.log", "maven-version.log", "logs/build.log",
                     "builds/x/.git/objects/ab/cd", "settings.xml", "trace/y", "builds/locked/z.jar"):
            (work / name).parent.mkdir(parents=True, exist_ok=True)
            (work / name).write_text("x", encoding="utf-8")
        (work / "builds/x/.git/objects/ab/cd").chmod(stat.S_IREAD)
        locked = work / "builds" / "locked"
        if os.name == "nt":
            handle = (locked / "z.jar").open("rb")
            self.addCleanup(handle.close)
        else:
            locked.chmod(0o555)
            self.addCleanup(locked.chmod, 0o755)

        with mock.patch("sys.stderr", new_callable=io.StringIO) as stderr:
            bench.clean(work)
        self.assertEqual({path.relative_to(work).as_posix() for path in work.rglob("*")},
                         {*bench.KEPT, "logs/build.log", "builds", "builds/locked", "builds/locked/z.jar"})
        self.assertEqual(stderr.getvalue().count("\n"), 1)
        self.assertIn(f"could not delete: {locked / 'z.jar'}", stderr.getvalue())

    def test_the_work_folder_is_cleaned_whatever_the_outcome(self):
        for name, arguments, stopped_by in (("succeeded", [], None),
                                            ("no-cocounit", ["--cocounit", "9.9.9"], SystemExit),
                                            ("interrupted", [], KeyboardInterrupt)):
            directory = self.folder / name
            # The fake replay edits a POM: Ctrl+C lands there.
            interrupt = mock.patch.object(bench, "edit_pom", side_effect=KeyboardInterrupt)
            with self.subTest(name):
                with interrupt if stopped_by is KeyboardInterrupt else contextlib.nullcontext(), \
                        self.assertRaises(stopped_by) if stopped_by else contextlib.nullcontext():
                    self.run_main(str(directory), *arguments)
                self.cleaned.assert_called_once_with(directory)
                self.printed.assert_any_call(f"work folder: {directory}")

    def profiled_replay(self, name, reference, changes, rounds=1, **options):
        """Replays, then moves the results aside; returns results.md and the fake's builds and commands."""
        self.maven.recordings, self.maven.commands = options.pop("recordings", {}), {}
        self.maven.builds.clear()
        rows = self.replay(reference, changes, rounds, **options)
        text = (self.folder / "results" / "results.md").read_text(encoding="utf-8")
        (self.folder / "results").rename(self.folder / name)
        return rows, text

    def breakdown_row(self, text, label):
        [row] = [line[2:-2].split(" | ") for line in text.splitlines() if line.startswith(f"| {label}")]
        return row[1:]

    def test_two_profiled_first_runs_follow_the_last_timed_build(self):
        start = self.commit("start", A="bug", ATest="1")
        fix = self.commit("fix A", A="good")
        reverse = bench.reversed_commits(self.source, fix, [("fix", fix, True)])
        jdk, profiled = fake_jdk(self.folder), ["profiled-without-selection", "profiled-Cocounit"]

        for mode, reference, changes in (("reverse", fix, reverse), ("forward", start, [("fix A", fix, None)])):
            for rounds in (1, 2):
                with self.subTest(mode, rounds=rounds):
                    timed, _ = self.profiled_replay(f"{mode}-{rounds}-timed", reference, changes, rounds)
                    rows, _ = self.profiled_replay(f"{mode}-{rounds}", reference, changes, rounds, jdk=jdk)
                    builds, commands = self.maven.builds, self.maven.commands
                    self.assertEqual([build[0] for build in builds[-2:]], profiled)
                    self.assertEqual(rows, timed)
                    self.assertEqual(self.environment, {"JAVA_HOME": str(jdk)})
                    self.assertEqual([log for log, (_, options) in commands.items()
                                      if "StartFlightRecording" in options], profiled)
                    self.assertEqual(commands[profiled[0]][0], commands[profiled[1]][0])
                    for log, before, _, _ in builds[-2:]:
                        self.assertNotIn("state.json", before)
                        options = commands[log][1]
                        self.assertIn("disk=true", options)
                        recordings = Path(re.search(r"filename=(\S+)", options)[1])
                        self.assertTrue(recordings.is_absolute())
                        self.assertEqual(recordings.as_posix().rsplit("/", 3)[1:],
                                         ["logs", "recordings", log.removeprefix("profiled-")])

        with self.subTest("STARTS alone"):
            _, text = self.profiled_replay("starts", fix, reverse, jdk=jdk, tools=[bench.NONE, "STARTS"])
            self.assertEqual([build[0] for build in self.maven.builds if build[0].startswith("profiled-")],
                             profiled[:1])
            self.assertIn("not profiled: Cocounit not chosen for this run", text)

        with self.subTest("no jfr"):
            _, text = self.profiled_replay("no-jfr", fix, reverse)
            self.assertFalse([build for build in self.maven.builds if build[0].startswith("profiled-")])
            self.assertIn("8u262", text)
            self.assertIn("8u262", str(self.printed.call_args_list))

    def test_the_breakdown_reads_each_category_per_side(self):
        self.commit("start", A="bug", ATest="1")
        fix = self.commit("fix A", A="good")
        maven = recording("org.codehaus.plexus.classworlds.launcher.Launcher -B verify",
                          event("jdk.ExecutionSample", H2), event("jdk.ExecutionSample", H2),
                          event("jdk.FileWrite", H2, duration="PT0.5S", path="db.mv.db"),
                          event("jdk.SocketRead", H2, duration="PT3S"), event("jdk.ClassLoad", duration="PT1M"),
                          {"type": "jdk.GarbageCollection", "values": {"sumOfPauses": "PT0.5S"}})
        other = recording("org.example.Server", event("jdk.ClassLoad", duration="PT100S"),
                          event("jdk.ExecutionSample", H2))

        def test_jvm(*extra, truncated=False):
            return recording(
                f"{self.folder}/surefirebooter1.jar", *extra,
                event("jdk.ExecutionSample", ("pro/cyberyon/cocounit/core/Agent", APP), truncated=truncated),
                event("jdk.ExecutionSample", ("org/h2/engine/Session", APP)),
                event("jdk.ExecutionSample", ("java/lang/Thread", None)),
                event("jdk.SocketRead", H2, duration="PT2S"), event("jdk.FileRead", duration="PT10S", path=None),
                event("jdk.FileRead", ("java/io/FileInputStream", None), duration="PT1.5S", path="a.txt"),
                event("jdk.ClassLoad", duration="PT0.5S"),
                {"type": "jdk.GarbageCollection", "values": {"sumOfPauses": "PT0.25S"}})

        side = {"maven.jfr": maven, "test-1.jfr": test_jvm(), "test-2.jfr": test_jvm(), "other.jfr": other}
        _, text = self.profiled_replay("results-read", fix, bench.reversed_commits(self.source, fix, [
            ("fix", fix, True)]), jdk=fake_jdk(self.folder), recordings={
            "profiled-without-selection": side,
            "profiled-Cocounit": {**side, "test-2.jfr": test_jvm({"type": "jdk.DataLoss", "values": {}},
                                                                 truncated=True)}})

        test_column = ["not conclusive (2 of 6 samples)", "4.0 s waited; not conclusive (0 of 6 samples)", "1.0",
                       "0.5", "3.0"]
        maven_column = ["not conclusive (0 of 2 samples)", "0.5 s waited; not conclusive (2 of 2 samples)", "60.0",
                        "0.5", "0.0"]
        for label, without, cocounit in [
                *zip(("Cocounit's code", "Database", "Class loading", "Garbage collection", "Waiting for the disk"),
                     zip(test_column, maven_column), zip(test_column, maven_column)),
                ("Samples with cut stacks", ("none", "none"), ("1", "none")),
                ("Lost data", ("none", "none"), ("1", "none")),
                ("Recordings read", ("4 of 4 files", ""), ("4 of 4 files", ""))]:
            with self.subTest(label):
                self.assertEqual(self.breakdown_row(text, label), [*without, *cocounit])

    def test_the_breakdown_says_how_it_counts_and_what_it_misses(self):
        self.commit("start", A="bug", ATest="1")
        fix = self.commit("fix A", A="good")
        changes = bench.reversed_commits(self.source, fix, [("fix", fix, True)])
        maven = recording(f"{self.folder}/plexus-classworlds.jar org.codehaus.plexus.classworlds.launcher.Launcher",
                          event("jdk.ClassLoad", duration="PT1S"))
        thin = recording(f"@{self.folder}/args org.apache.maven.surefire.booter.ForkedBooter",
                         *[event("jdk.ExecutionSample", ("x/Y", APP))] * 99)
        self.maven.stopped = "cocounit-maven-plugin"
        jdk, never_zero = fake_jdk(self.folder), "not measured (build failed ("

        _, text = self.profiled_replay("thin", fix, changes, jdk=jdk, recordings={"profiled-without-selection": {
            "maven.jfr": maven, "test.jfr": thin, "unreadable.jfr": "broken"}})

        printed = str(self.printed.call_args_list)
        self.assertTrue(self.breakdown_row(text, "Cocounit's code")[0].startswith("not conclusive (0 of 99 samples"))
        self.assertEqual(self.breakdown_row(text, "Recordings read")[0], "2 of 3 files")
        for part in (str(Path("logs", "recordings")).replace("\\", "\\\\"), "unread-", "jfr exited with 1",
                     "profiled-Cocounit.log"):
            self.assertIn(part, printed)
        for label in ("Cocounit's code", "Database", "Class loading", "Garbage collection", "Waiting for the disk",
                      "Samples with cut stacks", "Lost data", "Recordings read"):
            self.assertTrue(all(cell.startswith(never_zero) for cell in self.breakdown_row(text, label)[2:]))
        for sentence in ("measured", "estimated from samples", "must not be added up", "under 1 ms", "antivirus",
                         "logs/recordings"):
            self.assertIn(sentence, text)
        self.assertNotIn(str(self.folder), text)
        self.assertNotIn(self.folder.as_posix(), text)
        self.assertNotIn("-Dsecret=", text)

        with self.subTest("no test JVM recording"):
            _, text = self.profiled_replay("no-test-jvm", fix, changes, jdk=jdk, recordings={
                "profiled-without-selection": {"maven.jfr": maven, "unreadable.jfr": "broken"}})
            self.assertEqual(self.breakdown_row(text, "Recordings read")[0], "1 of 2 files")
            for label in ("Cocounit's code", "Database", "Class loading", "Waiting for the disk", "Lost data"):
                self.assertEqual(self.breakdown_row(text, label)[0], "not measured (no readable test JVM recording)")
            self.assertEqual(self.breakdown_row(text, "Class loading")[1], "1.0")
            printed = str(self.printed.call_args_list)
            self.assertIn("no readable test JVM recording", printed)
            self.assertIn("profiled-without-selection.log", printed)

        for document in ("README.md", ".claude/skills/benchmark/SKILL.md", "CONTEXT.md"):
            self.assertIn("profiled build", (bench.ROOT / document).read_text(encoding="utf-8").lower())

    def test_each_profiled_build_prints_its_line_like_a_timed_build(self):
        self.commit("start", A="bug", ATest="1")
        fix = self.commit("fix A", A="good")

        self.profiled_replay("lines", fix, bench.reversed_commits(self.source, fix, [("fix", fix, True)]),
                             jdk=fake_jdk(self.folder))

        printed = [call.args[0] for call in self.printed.call_args_list if call.args]
        for tool in (bench.NONE, "Cocounit"):
            with self.subTest(tool):
                self.assertTrue([line for line in printed
                                 if re.fullmatch(rf"profiled build, {tool}: [^:]+, 1 test classes, \d+\.\d s", line)],
                                printed)

    def test_a_frame_without_method_keeps_its_sample(self):
        """`jfr print --json` writes `"method": null` in some frames."""
        sample = event("jdk.ExecutionSample", ("pro/cyberyon/cocounit/core/Agent", APP))
        sample["values"]["stackTrace"]["frames"].append({"method": None, "lineNumber": 38, "type": "Interpreted"})

        _, counts = bench.figures([sample])

        self.assertEqual((counts["samples"], counts["Cocounit samples"]), (1, 1))

    def test_the_bench_stays_out_of_every_build(self):
        found = counted_sites(lambda text: text.count("bench.py") + text.count("bench/probe"),
                              ["**/pom.xml", "ci/gates.json", "ci/check.py", ".github/workflows/*.yml",
                               "cocounit-maven-plugin/src/it/**/*"])
        assert_listed_exactly(self, found, [])


if __name__ == "__main__":
    unittest.main()
