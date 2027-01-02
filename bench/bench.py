#!/usr/bin/env python3
"""Compares test selection tools on replayed commits of a Maven project.

  python3 bench/bench.py [<directory>]
      reverse replay: eleven merged changes taken out of Commons Lang
  python3 bench/bench.py [<directory>] --project digiwf-core --tool Cocounit --tool STARTS
      reverse replay of a multi-module project (or xs2a, xs2a-6.10), with the named tools
  python3 bench/bench.py [<directory>] --repository <url> --reference <commit> --branch <name>
      forward replay: each commit of the branch after the reference

<directory> defaults to bench/target/<project>-<date-time>. Results, logs,
clones and a Maven repository go under it; at the end, however the run ends,
only the results and the logs stay, with no manual deletion. On Windows,
enable LongPathsEnabled first, which needs administrator rights; without
them, name a short <directory>, for example at a drive root: with the
setting off, the bench refuses its default folder. The Maven wrapper
keeps Maven itself in ~/.m2/wrapper.
Standard library only. The README section "Compare with other tools" says more.
"""
import argparse
import contextlib
import csv
import datetime
import enum
import filecmp
import hashlib
import json
import os
import platform
import posixpath
import re
import shutil
import stat
import statistics
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree
from collections import Counter
from pathlib import Path
from typing import NamedTuple
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]
ROUNDS = 3
NONE = "without selection"
KEPT = {"results.md", "results.csv", "logs", "probe.log", "maven-version.log"}


def tool_row(group, artifact, version, seen_goal, bound_goals=(), configuration="", command=("test",)):
    """Returns the plugin block, what Maven runs, the goal line that proves a module was reached, artifact, version."""
    executions = "".join(f"<goal>{goal}</goal>" for goal in bound_goals)
    if bound_goals:
        executions = ("<executions><execution><id>bench</id>"
                      f"<goals>{executions}</goals></execution></executions>")
    return (f"<groupId>{group}</groupId><artifactId>{artifact}</artifactId>"
            f"<version>{version}</version>{configuration}{executions}",
            [part.format(plugin=f"{group}:{artifact}:{version}") for part in command],
            f"{artifact.removesuffix('-maven-plugin')}:{version}:{seen_goal}", artifact, version)


def cocounit_row(version):
    return tool_row("pro.cyberyon.cocounit", "cocounit-maven-plugin", version, "select", ["select"])


TOOLS = {
    NONE: ("", ["test"], None, None, None),
    "Cocounit": cocounit_row("2.1.1"),
    "Ekstazi": tool_row("org.ekstazi", "ekstazi-maven-plugin", "5.3.0", "select", ["select"]),
    # Without FINE, STARTS logs no selection time.
    "STARTS": tool_row("edu.illinois", "starts-maven-plugin", "1.4", "run",
                       command=["{plugin}:starts", "-DstartsLogging=FINE"]),
    # With one database per module, OpenClover misses dependents in other modules.
    "OpenClover": tool_row("org.openclover", "clover-maven-plugin", "5.1.1", "optimize",
                           ["setup", "optimize", "snapshot"],
                           "<configuration><singleCloverDatabase>true</singleCloverDatabase></configuration>"),
}
TOOL_ARTIFACTS = [artifact for *_, artifact, _ in TOOLS.values() if artifact]

LANG = "https://github.com/apache/commons-lang.git"
LANG_TAG = "eb5b11a25c9e61f9b25a540682816ebb103b735c"  # LANG_3_8_1
LANG_SUREFIRE = "2.22.2"
LANG_OPTIONS = ["-Drat.skip=true", "-Danimal.sniffer.skip=true"]
# Change taken out, its commit, whether a test class must fail without it.
CASES = [
    ("LANG-1397", "09ef69c5b51115300da6df43690cd455d83c8027", True),
    ("LANG-1364", "60412131f3679b720bcaaaf3dea4be666cefea7a", True),
    ("LANG-1131", "fc73151cfca36ea2641f340700dbe339b9e1f103", True),
    ("LANG-1350", "cc94767e7eabdfcf9d1cab1d8d1d8556864394c6", True),
    ("LANG-1060", "c8e61afdb89c58ea8ffaf04593da41ff0888d30e", True),
    ("LANG-1261", "1f56bd103d53c8c6ba7502c6586c26be01bfdb80", True),
    ("LANG-1226", "7e85d1cf54b1e467607a0019b56f91577ebe2e4f", True),
    ("LANG-1380", "f56931c176fef5e164b681c740746aebdccccec3", True),
    ("LANG-1374", "c614fbcc79615f93d2c60a153db6e82d7474c425", True),
    ("@Override only", "23c706ff915c4be7d371d3098fc8de2cc3aa2b67", False),
    ("same behaviour", "ae6a24dd439a7b778e35b484a3a6eae1a8eb64d7", False),
]

# Without these, OpenClover stops in a module where it selects nothing.
NO_TEST_IS_NO_FAILURE = ["-Dsurefire.failIfNoSpecifiedTests=false", "-Dfailsafe.failIfNoSpecifiedTests=false",
                         "-Dit.failIfNoSpecifiedTests=false"]
TASK_LIST = "digiwf-task/digiwf-tasklist-service/src/main"
TASK_MAPPER = f"{TASK_LIST}/java/de/muenchen/oss/digiwf/task/service/adapter/in/rest/mapper/TaskMapper.java"
TASK_API_PATCH = f"""\
--- a/{TASK_LIST}/api/openapi.yml
+++ b/{TASK_LIST}/api/openapi.yml
@@ -187,7 +187,7 @@ paths:
         404:
           description: Task not found.

-  /tasks/id/{{taskId}}/undefer:
+  /tasks/id/{{taskId}}/undeferred:
     parameters:
       - $ref: '#/components/parameters/TaskIdParam'
     post:
"""
TASK_MAPPER_PATCH = f"""\
--- a/{TASK_MAPPER}
+++ b/{TASK_MAPPER}
@@ -39,7 +39,7 @@ public interface TaskMapper {{
   @Mapping(target = "processName", source = "task.sourceReference.name")
   @Mapping(target = "processInstanceId", source = "task.sourceReference.instanceId")
   @Mapping(target = "variables", source = "task.payload")
-  @Mapping(target = "schemaRef", source = "schemaRef")
+  @Mapping(target = "schemaRef", ignore = true)
   @Mapping(target = "cancelable", source = "cancelable")
   @Mapping(target = "schemaType", source = "schemaType")
   @Mapping(target = "tag", source = "tag")
"""


class Project(NamedTuple):
    """A pinned project of the reverse replay."""
    repository: str
    commit: str
    java: int
    changes: list  # as CASES; a patch instead of a commit is applied as it is
    options: list
    surefire: str | None  # None: the project's own
    phase: str
    rounds: int
    mirrored: str = ""  # id of a repository that no longer answers


PROJECTS = {
    "commons-lang": Project(LANG, LANG_TAG, 8, CASES, LANG_OPTIONS, LANG_SUREFIRE, "test", ROUNDS),
    "digiwf-core": Project(
        "https://github.com/it-at-m/digiwf-core.git", "bd734914372010de62273a92bd1a424cbe569a10", 21,
        [("Lombok class ErrorApiImpl", "bd33c4d09e8287cc92f46dcbbdce8c7b7a756af3", True),
         ("OpenAPI description of the task list", TASK_API_PATCH, True),
         ("MapStruct mapper TaskMapper", TASK_MAPPER_PATCH, True)],
        NO_TEST_IS_NO_FAILURE, None, "verify", 1),
    "xs2a": Project(
        "https://github.com/adorsys/xs2a.git", "2603384ef166699b138c1511c39d14f950633737", 21,
        [("Lombok class AisConsent", "aafb3ed7b459d87a81d8ad93f502ea6c2bc5ffed", True),
         ("EndpointAccessChecker", "f01ad1aa22d1a1ca75cbff8a3cc04688fda32b23", True)],
        NO_TEST_IS_NO_FAILURE, None, "verify", 1, mirrored="gitlab-maven"),
    "xs2a-6.10": Project(
        "https://github.com/adorsys/xs2a.git", "4cefdb65499ed0873481a68d91f0a23396a09b3a", 8,
        [("AisConsent", "73c3bd73f0d21ec058117ea5de3aa2b4c81eba18", True)],
        NO_TEST_IS_NO_FAILURE, None, "verify", 1),
}
MAVEN_CENTRAL = "https://repo.maven.apache.org/maven2"

DOCUMENTATION = re.compile(r"\.md$|(^|/)src/(site|changes)/")
HUNK = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@", re.M)
CLASS_FILE = re.compile(r"(?:(.*)/)?target/(test-)?classes/([^$]*)(?:\$.*)?\.class")
FAILED_GOAL = re.compile(r"Failed to execute goal (\S+:\S+)")
ACTIVE_PROFILES = "org.apache.maven.plugins:maven-help-plugin:3.5.1:active-profiles"
FIRST_ERROR = re.compile(r"^\[ERROR\] +(\S.*?)\s*$", re.M)
COMPUTING_CHANGES = re.compile(r"COMPUTING CHANGES: (\d+)[.,](\d+)")
STOPPED_TEST_JVM = "SurefireBooterForkException"
PERIODIC_FULL_RUN = "so as to increase the accuracy of subsequent optimized runs"
NO_CLASS = ("", "", frozenset())


class Verdict(enum.Enum):
    """What a tool did in one build."""
    SELECTED = "selected"
    EVERY_TEST_CLASS = "ran every test class"
    PERIODIC_FULL_RUN = "periodic full run"
    FAILED = "build failed"


class Build(NamedTuple):
    """One Maven build; a test class is named `module/class`."""
    verdict: Verdict
    seconds: float
    selection_seconds: float | None
    ran: frozenset
    failed: frozenset
    modules: frozenset  # where the tool's goal ran
    failed_goal: str = ""
    integration: frozenset = frozenset()  # the integration test classes run


# Processes

def git(directory, *arguments, text=""):
    result = subprocess.run(["git", "-C", str(directory), *arguments], capture_output=True,
                            input=text.encode("utf-8", "surrogateescape"))
    if result.returncode:
        raise SystemExit(f"git {arguments[0]} failed: {result.stderr.decode('utf-8', 'replace')}")
    return result.stdout.decode("utf-8", "surrogateescape")


def run(command, directory, log, environment):
    """Runs Maven or the probe; returns (exit code, seconds)."""
    start = time.monotonic()
    with open(log, "wb") as output:
        code = subprocess.run(command, cwd=directory, env=environment, stdin=subprocess.DEVNULL,
                              stdout=output, stderr=subprocess.STDOUT).returncode
    return code, time.monotonic() - start


def maven(directory, log, environment, *arguments):
    wrapper = ROOT / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    # Else Maven walks up to Cocounit's own .mvn.
    return run([str(wrapper), *arguments], directory, log, {**environment, "MAVEN_BASEDIR": str(directory)})


def read_log(log):
    return Path(log).read_text(encoding="utf-8", errors="replace")


def java_version(jdk):
    try:
        # An option meant for another Java would stop this one.
        answer = subprocess.run([str(Path(jdk, "bin", "java")), "-version"], capture_output=True, text=True,
                                env={**os.environ, "JAVA_TOOL_OPTIONS": ""}).stderr
    except OSError as error:
        raise SystemExit(f"no JDK at {jdk} ({error}): name one with --jdk or JAVA_HOME") from error
    found = re.search(r'version "(?:1\.)?(\d+)', answer)
    if not found:
        raise SystemExit(f"cannot read the Java version of {jdk}: {answer.strip()}")
    return int(found[1])


def build_environment(jdk, java):
    """The same environment for every build, free of the maintainer's own options."""
    environment = {name: value for name, value in os.environ.items()
                   if name not in ("MAVEN_OPTS", "MAVEN_ARGS", "MAVEN_BASEDIR", "JAVA_TOOL_OPTIONS")}
    environment["JAVA_HOME"] = str(jdk)
    if java >= 11:
        environment["JAVA_TOOL_OPTIONS"] = "-Djdk.attach.allowAttachSelf=true"
        if 18 <= java <= 23:
            environment["JAVA_TOOL_OPTIONS"] += " -Djava.security.manager=allow"
    return environment


# Commits

def first_parent_commits(source, reference, branch):
    """Returns the reference and the changes after it, as (subject, commit, None)."""
    for option, value in (("--reference", reference), ("--branch", branch)):
        if value.startswith("-"):
            raise SystemExit(f"{option} {value}: not a name of a commit or a branch")

    def resolve(revision):
        found = subprocess.run(["git", "-C", str(source), "rev-parse", "--verify", "--quiet", revision + "^{commit}"],
                               capture_output=True, text=True)
        return found.stdout.strip()

    head = resolve(f"refs/remotes/origin/{branch}")
    if not head:
        raise SystemExit(f"--branch {branch}: unknown branch of the repository")
    start = resolve(reference)
    if not start:
        raise SystemExit(f"--reference {reference}: unknown commit of the repository")
    line = git(source, "rev-list", "--first-parent", "--reverse", head).split()
    if start not in line:
        raise SystemExit(f"--reference {reference}: not on the first-parent line of {branch}")
    if start == head:
        raise SystemExit(f"--reference {reference}: already the head of {branch}, nothing to replay")
    return start, [(git(source, "show", "--no-patch", "--format=%s", commit).strip(), commit, None)
                   for commit in line[line.index(start) + 1:]]


def reversed_commits(source, tag, cases):
    """One commit per case: the tag without the main code of the case's change, or with its prepared patch."""
    changes = []
    for label, change, must_fail in cases:
        if "\n" in change:
            patch, direction, shown, subject = change, [], "prepared change", f"Prepare {label}"
        else:
            patch = git(source, "diff-tree", "-p", "--no-ext-diff", change + "^", change, "--",
                        ":(glob)**/src/main/**")
            direction, shown, subject = ["-R"], change[:9], f"Take out {change}"
        git(source, "read-tree", tag)
        git(source, "apply", *direction, "--cached", "--whitespace=nowarn", text=patch)
        tree = git(source, "write-tree").strip()
        # `git commit-tree` adds the current date: the id would change at every run.
        commit = git(source, "hash-object", "-t", "commit", "-w", "--stdin", text=(
            f"tree {tree}\nparent {tag}\nauthor bench <bench@localhost> 0 +0000\n"
            f"committer bench <bench@localhost> 0 +0000\n\n{subject}\n")).strip()
        changes.append((f"{label} ({shown})", commit, must_fail))
    return changes


def changed_lines(source, old, new):
    """Returns {changed path: [(old start, old count, new start, new count)]}."""
    difference = ["--literal-pathspecs", "diff-tree", "-r", "--no-renames", "--no-ext-diff"]
    return {path: [tuple(int(number or 1) for number in hunk)
                   for hunk in HUNK.findall(git(source, *difference, "-p", "-U0", old, new, "--", path))]
            for path in git(source, *difference, "--name-only", "-z", old, new).split("\0")[:-1]}


# Folders

def folder_name(tool):
    """A space would break tests and JVM options in that tool's builds alone."""
    return tool.replace(" ", "-")


def clone(source, directory):
    git(source, "clone", "-q", "--no-checkout", "--shared", "-c", "core.autocrlf=false", "-c", "core.longpaths=true",
        str(source), str(directory))


def restore(recorded, live):
    """Copies only what differs: a full copy makes OpenClover instrument every file again."""
    def remove(path):
        shutil.rmtree(path) if path.is_dir() and not path.is_symlink() else path.unlink()

    comparison = filecmp.dircmp(recorded, live, ignore=[])
    for name in comparison.right_only + comparison.common_funny:
        remove(live / name)
    for name in comparison.left_only + comparison.common_funny:
        if (recorded / name).is_dir():
            shutil.copytree(recorded / name, live / name, symlinks=True)
        else:
            shutil.copy2(recorded / name, live / name, follow_symlinks=False)
    for name in comparison.diff_files + comparison.funny_files:
        shutil.copy2(recorded / name, live / name)
    for name in comparison.common_dirs:
        restore(recorded / name, live / name)


def put(directory, commit, tool, surefire):
    """Checks the commit out, then adds the tool and the Surefire version to its POM."""
    # A copied folder has new inodes: unrefreshed, git rewrites and redates every source.
    subprocess.run(["git", "-C", str(directory), "update-index", "-q", "--refresh"], capture_output=True)
    git(directory, "checkout", "-q", "-f", commit)
    edit_pom(directory / "pom.xml", tool, surefire)


def refuse(reason):
    # The cleanup deletes the clone, so its path is never named.
    raise SystemExit(f"the root pom.xml {reason}. The bench cannot add the tools to this build file: "
                     "choose a reference commit and a branch whose root pom.xml allows it.")


def refuse_active_tools(directory, arguments, environment, log):
    """Stops when Maven, run as the builds are, activates a root POM profile that declares a tool."""
    pom = directory / "pom.xml"
    # Maven names a profile without <id> "default".
    declaring = [(profile.findtext("{*}id", "").strip() or "default", artifact.text.strip())
                 for profile in ElementTree.parse(pom).iterfind("{*}profiles/{*}profile")
                 for artifact in profile.iterfind(".//{*}plugin/{*}artifactId")
                 if (artifact.text or "").strip() in TOOL_ARTIFACTS]
    if not declaring:
        return
    answer = log.with_suffix(".txt").resolve()
    code, _ = maven(directory, log, environment, ACTIVE_PROFILES, f"-Doutput={answer}", *arguments)
    if code or not answer.exists():
        raise SystemExit(f"the root pom.xml: Maven cannot say which of its profiles are active, see {log}. "
                         f"If it cannot resolve {ACTIVE_PROFILES.rsplit(':', 1)[0]}, make that plugin reachable "
                         "from the builds' repositories, then run again.")
    found = set(re.findall(r"^ - (.+?) \(source: ", answer.read_text(encoding="utf-8"), re.M))
    if active := [(id_, artifact) for id_, artifact in declaring if id_ in found]:
        ids = list(dict.fromkeys(id_ for id_, _ in active))
        remedy = ("-P cannot name a profile whose id holds a comma, since Maven splits -P on the comma"
                  if any("," in id_ for id_ in ids) else
                  f"leave it out with '--maven-option=-P{','.join('!' + id_ for id_ in ids)}'")
        refuse(f"already declares {', '.join(sorted({artifact for _, artifact in active}))} in the "
               f"profile{'s' if len(ids) > 1 else ''} {', '.join(ids)}, active in the bench's builds: {remedy}")


def edit_pom(pom, tool, surefire):
    try:
        tree = ElementTree.parse(pom)
    except OSError as error:
        refuse(f"cannot be read ({error.strerror})")
    except ElementTree.ParseError as error:
        refuse(f"cannot be read ({error})")
    project = tree.getroot()
    namespace, _, name = project.tag.rpartition("}")
    if name != "project":
        refuse(f"its root is <{name}>, not <project>")
    # A profile's tool is refused only if Maven activates it.
    for section in project:
        if not section.tag.endswith("profiles"):
            for artifact in section.iterfind(".//{*}plugin/{*}artifactId"):
                if (artifact.text or "").strip() in TOOL_ARTIFACTS:
                    refuse(f"already declares {artifact.text.strip()}")
    namespace = namespace.lstrip("{")
    ElementTree.register_namespace("", namespace)

    def add(parent, tag):
        return ElementTree.SubElement(parent, f"{{{namespace}}}{tag}" if namespace else tag)

    def child(parent, tag):
        found = parent.find("{*}" + tag)
        return add(parent, tag) if found is None else found

    # A POM's own order wins over the command line.
    for order in project.iterfind(".//{*}runOrder"):
        order.text = "alphabetical"
    plugins = child(child(project, "build"), "plugins")
    if surefire:
        declared = [entry for entry in plugins if (entry.findtext("{*}artifactId") or "").strip()
                    == "maven-surefire-plugin"]
        if not declared:
            declared = [add(plugins, "plugin")]
            child(declared[0], "artifactId").text = "maven-surefire-plugin"
        child(declared[0], "version").text = surefire
    if TOOLS[tool][0]:
        plugins.insert(0, ElementTree.fromstring(f'<plugin xmlns="{namespace}">{TOOLS[tool][0]}</plugin>'))
    tree.write(pom, encoding="utf-8", xml_declaration=True)


# Builds

def read_reports(directory, kinds=("surefire", "failsafe")):
    """Returns [(test class, whether it failed, when its report was written in ms)]."""
    reports = []
    for report in (found for kind in kinds for found in directory.glob(f"**/target/{kind}-reports/TEST-*.xml")):
        suite = ElementTree.parse(report).getroot()
        if int(suite.get("tests")):
            module = report.parents[2].relative_to(directory).as_posix()
            reports.append((posixpath.join("" if module == "." else module, suite.get("name").split("$")[0]),
                            int(suite.get("errors")) + int(suite.get("failures")) > 0,
                            report.stat().st_mtime_ns / 1e6))
    return reports


def delete_reports(directory):
    """A report of an earlier build would read as a test class run."""
    for kind in ("surefire", "failsafe"):
        for reports in list(directory.glob(f"**/target/{kind}-reports")):
            shutil.rmtree(reports)


def answerable(tool, build):
    """The test classes of a build without selection that the tool has to run or skip."""
    return build.ran if "test" in TOOLS[tool][1] else build.ran - build.integration


def build(directory, tool, arguments, environment, log, expected, phase="test"):
    """Runs one timed build; `expected` holds the test classes the tool answers for."""
    delete_reports(directory)
    command = [phase if part == "test" else part for part in TOOLS[tool][1]]
    code, seconds = maven(directory, log, environment, *command, *arguments)
    text = read_log(log)
    if failure := failure_of(code, text):
        return Build(Verdict.FAILED, seconds, None, frozenset(), frozenset(), frozenset(), failure)
    reports = read_reports(directory)
    ran = frozenset(name for name, _, _ in reports)
    reached = set(re.findall(rf"--- {re.escape(TOOLS[tool][2])} \([^)]*\) @ (\S+) ---", text)
                  if TOOLS[tool][2] else ())
    modules = frozenset(module for module in map(posixpath.dirname, expected | ran)
                        if (directory / module / "pom.xml").exists() and ElementTree.parse(
                            directory / module / "pom.xml").findtext("{*}artifactId", "").strip() in reached)
    return Build(verdict_of(text, expected, ran), seconds, selection_seconds(text), ran,
                 frozenset(name for name, failed, _ in reports if failed), modules,
                 integration=frozenset(name for name, _, _ in read_reports(directory, ["failsafe"])))


def failure_of(code, log_text):
    """The goal that stopped the build, else Maven's first error, or an empty text."""
    # Told to ignore test failures, Maven exits 0 even when a test JVM crashed.
    if not code:
        return "a test JVM stopped" if STOPPED_TEST_JVM in log_text else ""
    if goal := FAILED_GOAL.search(log_text):
        return goal[1]
    error = FIRST_ERROR.search(log_text)
    # The results name no path of the machine.
    return error[1] if error and not re.search(r"[/\\]", error[1]) else "no goal named in its log"


def verdict_of(log_text, expected, ran):
    if PERIODIC_FULL_RUN in log_text:
        return Verdict.PERIODIC_FULL_RUN
    return Verdict.SELECTED if expected - ran else Verdict.EVERY_TEST_CLASS


def selection_seconds(log_text):
    """Only STARTS logs the time it takes to find the affected test classes."""
    times = [float(f"{whole}.{decimals}") for whole, decimals in COMPUTING_CHANGES.findall(log_text)]
    return sum(times) if times else None


# Execution trace

def probe(directory, probe_directory, environment, log, execution="-"):
    folders = sorted(folder.relative_to(directory).as_posix() for kind in ("classes", "test-classes")
                     for folder in directory.glob(f"**/target/{kind}"))
    class_path = os.pathsep.join(str(probe_directory / "target" / entry) for entry in ("classes", "dependency/*"))
    code, _ = run([str(Path(environment["JAVA_HOME"], "bin", "java")), "-cp", class_path, "Probe",
                   str(execution), str(directory), *folders], directory, log, environment)
    if code:
        raise SystemExit(f"the probe cannot read the classes: see {log}")
    return parse_probe(read_log(log))


def parse_probe(text):
    """Returns ({class file: (digest, source, code lines)}, [(start in ms, {source: lines run})]).

    A source is named by its class folder: `core/target/classes/org/example/A.java`.
    """
    digests, code, sessions = {}, {}, []
    for line in text.splitlines():
        kind, *fields = line.split("\t")
        if kind == "class":
            digests[fields[0]] = fields[1]
        elif kind == "session":
            sessions.append((int(fields[0]), {}))
        elif kind in ("code", "ran"):
            file, source_name, numbers = fields
            source = "" if source_name == "null" else posixpath.join(posixpath.dirname(file), source_name)
            lines = {int(number) for number in numbers.split(",") if number}
            if kind == "code":
                code[file] = (source, frozenset(lines))
            elif lines:
                sessions[-1][1].setdefault(source, set()).update(lines)
    return {file: (digest, *code.get(file, NO_CLASS[1:])) for file, digest in digests.items()}, sessions


def trace_agent(probe_directory):
    [agent] = probe_directory.glob("target/dependency/org.jacoco.agent-*-runtime.jar")
    return agent


def trace(directory, commit, surefire, probe_directory, arguments, environment, log, phase):
    """Builds the commit with one traced JVM per test class."""
    put(directory, commit, NONE, surefire)
    delete_reports(directory)
    execution = directory.parent / "trace.exec"
    execution.unlink(missing_ok=True)
    agent = trace_agent(probe_directory)
    options = f"-javaagent:{agent}=destfile={execution} {environment.get('JAVA_TOOL_OPTIONS', '')}"
    code, _ = maven(directory, log, {**environment, "JAVA_TOOL_OPTIONS": options.strip()},
                    phase, "-DforkCount=1", "-DreuseForks=false", *arguments)
    traced, failure = None, failure_of(code, read_log(log))
    reason = f"build failed ({failure})" if failure else "the build left no trace file"
    if not failure and execution.exists():
        _, sessions = probe(directory, probe_directory, environment, log.with_suffix(".probe.log"), execution)
        traced = lines_by_test_class(read_reports(directory), sessions)
        reason = "a test class has no traced JVM of its own"
    if traced is None:
        print(f"execution trace of {commit}: {reason}, so the changes compared with it are not observable: see {log}",
              flush=True)
    return traced


def lines_by_test_class(reports, sessions):
    """Returns {test class: {source: lines run}}, or None when one has no JVM of its own."""
    # Maven's own JVM starts first.
    test_sessions = sorted(sessions, key=lambda session: session[0])[1:]
    traced, previous = {}, 0
    for name, _, written in sorted(reports, key=lambda report: report[2]):
        # A test may start JVMs of its own.
        # ponytail: a class that ran no test passes its JVM on; read empty reports to fix.
        own = [lines for start, lines in test_sessions if previous < start <= written]
        # A nested test class has its own report but shares the JVM.
        if not own and name not in traced:
            return None
        merged = traced.setdefault(name, {})
        for lines in own:
            for source, numbers in lines.items():
                merged.setdefault(source, set()).update(numbers)
        previous = written
    return traced


# Judging

def test_class_of(file):
    """Returns `module/class` for a class file of the test output, else None."""
    found = CLASS_FILE.fullmatch(file)
    return posixpath.join(found[1] or "", found[3].replace("/", ".")) if found and found[2] else None


def is_compiled_from(source, path):
    found = re.fullmatch(r"(?:(.*)/)?target/(?:test-)?classes/(.*)", source)
    return bool(found) and path.startswith(f"{found[1]}/" if found[1] else "") and f"/{path}".endswith("/" + found[2])


def exposure(old, new, change, traced, test_classes):
    """What a change reaches, by the trace of the old state.

    `old` and `new` hold the class files as `parse_probe` returns them, `change`
    the hunks of `changed_lines`, `traced` the result of `trace`. Returns sets of
    test classes (dependent, through changed code, on changed lines, new or
    changed themselves), then whether the trace could see the whole change.
    """
    observable = traced is not None
    traced = traced or {}
    classes = {**old, **new}
    changed_files = {file for file in classes if old.get(file, NO_CLASS)[0] != new.get(file, NO_CLASS)[0]}
    changed_sources = {classes[file][1] for file in changed_files}
    own = {test_class_of(file) for file in changed_files} & test_classes

    def code_lines(compiled, source):
        return set().union(*(lines for _, name, lines in compiled.values() if name == source))

    def through(source):
        return {name for name, lines in traced.items() if source in lines}

    def judged_directly(source):
        owners = {test_class_of(file) for file in classes if classes[file][1] == source} & test_classes.union(traced)
        return bool(owners) and through(source) <= owners

    dependent, through_code, on_lines = set(own), set(), set()
    executed = {source: set() for source in changed_sources}
    sources = {source for _, source, _ in classes.values()}
    for path, hunks in change.items():
        if DOCUMENTATION.search(path):
            continue
        compiled = {source for source in sources if is_compiled_from(source, path)}
        observable &= bool(compiled)
        for source in compiled:
            dependent |= through(source)
            if source not in changed_sources:
                continue
            through_code |= through(source)
            old_lines, new_lines = code_lines(old, source), code_lines(new, source)
            for old_start, old_count, new_start, new_count in hunks:
                before = old_lines.intersection(range(old_start, old_start + old_count))
                executed[source] |= before
                if not before and new_lines.intersection(range(new_start, new_start + new_count)):
                    observable &= judged_directly(source)
    # ponytail: a constant changed beside an executed line hides its users; compare constant pools to find them.
    observable &= all(lines or judged_directly(source) for source, lines in executed.items())
    for name, lines in traced.items():
        if any(lines.get(source, set()) & changed for source, changed in executed.items()):
            on_lines.add(name)
    return dependent & test_classes, through_code & test_classes, on_lines & test_classes, own, observable


def judge(build, without, before, apart, reached):
    """Puts each test class the build skipped in one level at most.

    `without` holds the builds without selection of the same state, `before`
    those of the old state, `reached` the result of `exposure`.
    """
    dependent, through_code, on_lines, own, _ = reached
    apart = apart | set().union(*(old.failed for old in before))
    skipped = set().union(*(reference.ran for reference in without)) - build.ran - apart
    certain = skipped.intersection(*(reference.failed for reference in without))
    suspected = skipped & (on_lines | own) - certain
    return {"dependent": dependent, "needless": set(build.ran - dependent), "certain": certain,
            "suspected": suspected, "gap": (skipped & through_code) - certain - suspected, "apart": apart}


def judge_all(changes, builds, exposures, previous, rounds):
    """Returns [(change, tool, round, build, levels or None)], in the order of the builds."""
    unstable = set()
    for state in builds.values():
        failures = [build.failed for build in state[NONE] if build.verdict != Verdict.FAILED]
        if failures:
            unstable |= set().union(*failures) - failures[0].intersection(*failures)
    reference = next(iter(builds))
    judged = []
    for number in range(rounds):
        # Each round starts from the state recorded at the reference.
        broken = {tool: set().union(*(without_tool_failures(builds[reference], build) for build in recordings))
                  for tool, recordings in builds[reference].items()}
        for change in changes:
            state = builds.get(change[1], {})
            for tool in TOOLS:
                timed = state.get(tool, [])
                if change[2] is None and tool == NONE:
                    # Every second build is timed. A failed untimed one replaces it.
                    timed = [build for index, build in enumerate(timed)
                             if index % 2 or build.verdict == Verdict.FAILED]
                if number >= len(timed):
                    continue
                build = timed[number]
                levels = None
                if build.verdict != Verdict.FAILED:
                    broken[tool] |= without_tool_failures(state, build)
                    if change[1] in exposures:
                        without = [other._replace(ran=answerable(tool, other)) for other in state[NONE]]
                        levels = judge(build, without, builds[previous[change[1]]][NONE],
                                       unstable | broken[tool], exposures[change[1]])
                judged.append((change, tool, number + 1, build, levels))
    return judged


def without_tool_failures(state, build):
    """The test classes that fail with the tool and never without it."""
    return set(build.failed).difference(*(reference.failed for reference in state[NONE]))


def problem(change, builds):
    """Why a change proves nothing, or an empty text."""
    _, commit, must_fail = change
    without = builds[commit][NONE]
    if any(build.verdict == Verdict.FAILED for build in without):
        return ("does not build without selection, skipped for every tool" if must_fail is None
                else "invalid: does not build without selection")
    known = set().union(*(build.failed for build in builds[next(iter(builds))][NONE]))
    failing = without[0].failed.intersection(*(build.failed for build in without)) - known
    if must_fail and not failing:
        return "invalid: no test class fails without selection"
    if must_fail is False and failing:
        return f"invalid: fails without selection though nothing should: {' '.join(sorted(failing))}"
    return ""


def explain(first, later):
    """Says whether a tool selected, or why not.

    `first` is its recording and `later` its other builds, each with the test
    classes run without selection. Returns (reason, modules not reached, modules
    reached where it skipped nothing).
    """
    verdicts = {build.verdict for build, _ in later}
    completed = [(build, expected) for build, expected in [first, *later] if build.verdict != Verdict.FAILED]
    with_tests = {posixpath.dirname(name) for _, expected in [first, *later] for name in expected}
    reached = set().union(*(build.modules for build, _ in completed))
    missed = with_tests - reached if completed else set()
    if Verdict.SELECTED in verdicts:
        skipped_in = {posixpath.dirname(name) for build, expected in later if build.verdict != Verdict.FAILED
                      for name in expected - build.ran}
        return Verdict.SELECTED.value, missed, (with_tests & reached) - skipped_in
    reasons = [f"build failed ({goal})" for goal in sorted(
        {build.failed_goal for build, _ in later if build.verdict == Verdict.FAILED})]
    if Verdict.EVERY_TEST_CLASS in verdicts:
        reasons.append(Verdict.EVERY_TEST_CLASS.value)
    if not reasons:
        reasons = ["only periodic full runs" if later else "no build after its first run"]
    return "did not select: " + ", ".join(reasons), missed, set()


# Results

READING = [
    "The tools are listed in a fixed order, which is no ranking. Read the outcome beside a time: a build that "
    "fails or runs every test class is no fast selection.",
    "Dependent: the trace sees the test class in a changed source file. The bench adds the test classes that "
    "are themselves new or changed. Needlessly run: any other test class run.",
    "Certain miss: the test class fails without selection and the tool did not run it.",
    "Suspected miss: the tool did not run a test class that goes through changed lines, or that is itself new "
    "or changed. A person must read it, since test order or a cache can explain it. It never ranks a tool.",
    "Class-level gap: the skipped test class goes through a changed class, not its changed lines. Information only.",
    "Not observable: the trace cannot see the change, such as added code or a library version, or the trace "
    "itself failed or ran two test classes in one JVM.",
    "Apart: the test class already failed, is unstable, or fails because of the tool. It counts as no miss.",
    "STARTS compiles twice, as its goal starts a build of its own. Selection time is what the tool logs to "
    "find the affected test classes; the others log none.",
]
INTEGRATION_READING = [
    "STARTS ends before the integration tests. Its times leave them out, so its first-run overhead is not "
    "available, and none of them counts as its miss.",
]
WEAK_PROOF = ("No tool has a certain miss. That is a weak proof: a change breaks few test classes, "
              "if any, so a wrong skip of any other one stays unseen.")
REVERSE_READING = [
    "A change named with a commit is an upstream change taken out. A prepared change was written for the bench.",
]
FORWARD_READING = [
    "Build times are a single measure when the replay has one round. The build without selection is the "
    "second of two, so it may compile less.",
    "Test classes run in alphabetical order unless a module's POM sets its own.",
]


def cell(text):
    """A commit subject must not add a column or a tag."""
    return str(text).replace("&", "&amp;").replace("<", "&lt;").replace("|", "&#124;").replace("\n", " ")


def table(header, rows):
    return ["| " + " | ".join(map(cell, row)) + " |" for row in [header, ["---"] * len(header), *rows]] + [""]


def seconds_text(seconds, decimals=1):
    return "not available" if seconds is None else f"{seconds:.{decimals}f}"


def outcome(build):
    text = build.verdict.value
    if build.verdict == Verdict.FAILED:
        return f"{text} ({build.failed_goal})"
    return f"{text}, {len(build.failed)} failing" if build.failed else text


def names(test_classes, observable=True):
    listed = " ".join(sorted(test_classes))
    if observable:
        return listed or "0"
    return f"not observable; seen: {listed}" if listed else "not observable"


def write_results(directory, facts, changes, builds, exposures, previous, rounds=ROUNDS, not_run=frozenset(),
                  breakdown=()):
    judged = judge_all(changes, builds, exposures, previous, rounds)
    write_csv(directory / "results.csv", judged, builds, exposures)
    forward = changes[0][2] is None
    with_integration = bool(not_run) or any(integration_of(state) for state in builds.values())
    reading = (READING + (INTEGRATION_READING if with_integration else [])
               + (FORWARD_READING if forward else REVERSE_READING))
    lines = ["# Test selection tools compared", ""]
    lines += table(["Setting", "Value"], facts)
    lines += ["## How to read", ""] + [f"- {sentence}" for sentence in reading]
    levels = [result for _, tool, _, _, result in judged if tool != NONE and result]
    if levels and not any(result["certain"] for result in levels):
        lines.append(f"- {WEAK_PROOF}")
    lines += ["", "## Tools", ""] + tools_table(changes, builds, with_integration)
    if with_integration:
        lines += ["Integration test classes not run, because each fails here without selection at the pinned commit: "
                  + (cell(" ".join(sorted(not_run))) or "none"), ""]
    lines += ["## Changes", ""] + changes_table(judged, builds, exposures, forward) + list(breakdown)
    (directory / "results.md").write_text("\n".join(lines), encoding="utf-8", newline="\n",
                                          errors="backslashreplace")


def write_csv(path, judged, builds, exposures):
    with open(path, "w", encoding="utf-8", newline="", errors="backslashreplace") as output:
        writer = csv.writer(output)
        writer.writerow(["change", "commit", "note", "tool", "round", "outcome", "build seconds",
                         "selection seconds", "test classes run", "integration test classes run",
                         "test classes failed", "dependent", "needlessly run", "certain misses",
                         "suspected misses", "class-level gaps", "apart"])
        for change, tool, number, build, levels in judged:
            row = [change[0], change[1], problem(change, builds), tool, number, outcome(build),
                   seconds_text(build.seconds), seconds_text(build.selection_seconds, 3)]
            if levels is None:
                row += ["not available"] * 9
            else:
                observable = exposures[change[1]][-1]
                row += [names(build.ran), names(build.integration), names(build.failed),
                        names(levels["dependent"], observable),
                        names(levels["needless"]) if observable else names((), False), names(levels["certain"]),
                        names(levels["suspected"], observable), names(levels["gap"], observable),
                        names(levels["apart"])]
            writer.writerow(row)


def tools_table(changes, builds, with_integration):
    reference = next(iter(builds))

    integration = frozenset().union(*(integration_of(state) for state in builds.values()))

    def integration_cell(made):
        if not integration:
            return "none run without selection"
        if not any(expected & integration for _, expected in made):
            return "never runs them"
        completed = [(build, expected & integration) for build, expected in made if build.verdict != Verdict.FAILED]
        if not completed:
            return "not available"
        return "selected" if any(expected - build.ran for build, expected in completed) else "ran all"

    baseline = builds[reference][NONE][-1].seconds
    rows = [[NONE, "every test class runs", "", "", "", seconds_text(baseline), ""]]
    for tool in list(TOOLS)[1:]:
        if tool not in builds[reference]:
            rows.append([tool, "not chosen for this run", "", "", "", "", ""])
            continue
        first = builds[reference][tool][-1]
        made = [(build, set().union(*(answerable(tool, without) for without in builds[commit][NONE])))
                for commit, build in [(reference, first), *(
                    (commit, build) for _, commit, _ in changes for build in builds.get(commit, {}).get(tool, []))]]
        reason, missed, idle = explain(made[0], made[1:])
        failed = first.verdict == Verdict.FAILED
        # Its time leaves out the integration tests of the baseline.
        shorter = with_integration and "test" not in TOOLS[tool][1]
        rows.append([tool, reason,
                     "not available" if all(build.verdict == Verdict.FAILED for build, _ in made)
                     else " ".join(module or "." for module in sorted(missed)) or "none",
                     " ".join(module or "." for module in sorted(idle)) or "none", integration_cell(made),
                     seconds_text(first.seconds) + (f", {outcome(first)}" if failed else ""),
                     "not available" if failed or shorter else f"{first.seconds - baseline:+.1f}"])
    return table(["Tool", "Selection", "Modules not reached", "Modules reached, no test class skipped",
                  "Integration tests", "First run (s, single measure)", "First-run overhead (s)"], rows)


def integration_of(state):
    """The integration test classes run without selection in one state."""
    return frozenset().union(*(build.integration for build in state.get(NONE, ())))


def changes_table(judged, builds, exposures, forward):
    groups = {}
    for change, tool, _, build, levels in judged:
        groups.setdefault((change, tool), []).append((build, levels))
    rows = []
    for (change, tool), results in groups.items():
        note = problem(change, builds)
        outcomes = [outcome(build) for build, _ in results]
        # The time of a failed build is shown only when no other exists.
        times = [build.seconds for build, levels in results if levels] or [build.seconds for build, _ in results]
        selection = [build.selection_seconds for build, _ in results if build.selection_seconds is not None]
        rows.append([change[0] + (f" ({change[1][:9]})" if forward else "") + (f": {note}" if note else ""), tool,
                     "; ".join(f"{text} ({outcomes.count(text)} of {len(outcomes)})" if len(set(outcomes)) > 1
                               else text for text in dict.fromkeys(outcomes)),
                     *map(seconds_text, (statistics.median(times), min(times), max(times))),
                     seconds_text(statistics.median(selection) if selection else None, 3),
                     *levels_cells([(build, levels) for build, levels in results if levels],
                                   exposures.get(change[1]), integration_of(builds[change[1]]))])
    return table(["Change", "Tool", "Outcome", "Median (s)", "Minimum (s)", "Maximum (s)", "Selection time (s)",
                  "Run", "Dependent", "Needlessly run", "Certain misses", "Suspected misses", "Class-level gaps",
                  "Apart"], rows)


def levels_cells(results, reached, integration=frozenset()):
    """The counts and the names of one tool's rounds, merged."""
    if not results:
        return ["not available"] * 7

    def span(sizes):
        return "–".join(str(size) for size in sorted({min(sizes), max(sizes)}))

    def count(found):
        unit = span([len(test_classes - integration) for test_classes in found])
        if not integration:
            return unit
        return f"{unit} unit, {span([len(test_classes & integration) for test_classes in found])} integration"

    def merged(level):
        return set().union(*(levels[level] for _, levels in results))

    observable = reached[-1]
    dependent, apart = count([levels["dependent"] for _, levels in results]), merged("apart")
    return [count([build.ran for build, _ in results]),
            dependent if observable else "not observable" + (f"; seen: {dependent}" if merged("dependent") else ""),
            count([levels["needless"] for _, levels in results]) if observable else "not observable",
            names(merged("certain") - apart), names(merged("suspected") - apart, observable),
            names(merged("gap") - apart, observable), names(apart)]


# Profiled builds

WAIT_THRESHOLD_MS = 1
CONCLUSIVE_SAMPLES = 100
TEST_JVM, MAVEN_JVM = "test JVM", "Maven's JVM"
WAIT_EVENTS = ("jdk.FileRead", "jdk.FileWrite", "jdk.FileForce", "jdk.SocketRead", "jdk.SocketWrite")
RECORDED_EVENTS = ",".join(["jdk.JVMInformation", "jdk.ExecutionSample", "jdk.ClassLoad", "jdk.GarbageCollection",
                            "jdk.DataLoss", *WAIT_EVENTS])
RECORDING_SETTINGS = (
    '<?xml version="1.0" encoding="UTF-8"?>\n<configuration version="2.0">\n'
    '<event name="jdk.JVMInformation"><setting name="enabled">true</setting>'
    '<setting name="period">beginChunk</setting></event>\n'
    '<event name="jdk.ExecutionSample"><setting name="enabled">true</setting>'
    '<setting name="period">20 ms</setting></event>\n'
    '<event name="jdk.ClassLoad"><setting name="enabled">true</setting><setting name="stackTrace">false</setting>'
    '<setting name="threshold">0 ms</setting></event>\n'
    '<event name="jdk.GarbageCollection"><setting name="enabled">true</setting>'
    '<setting name="threshold">0 ms</setting></event>\n'
    '<event name="jdk.DataLoss"><setting name="enabled">true</setting></event>\n'
    + "".join(f'<event name="{name}"><setting name="enabled">true</setting><setting name="stackTrace">true</setting>'
              f'<setting name="threshold">{WAIT_THRESHOLD_MS} ms</setting></event>\n' for name in WAIT_EVENTS)
    + "</configuration>\n")
# Java's Duration.toString, as `jfr print --json` writes every duration.
DURATION = re.compile(r"PT(?:(-?\d+)H)?(?:(-?\d+)M)?(?:(-?\d+(?:\.\d+)?)S)?")
PROFILE_READING = [
    "Each side is one more first run of the reference commit, from a fresh clone, made after the timed builds. "
    "Neither enters any other table.",
    "Measured: a sum of recorded durations. Estimated from samples: a share of the execution samples, given with "
    f"their count. Under {CONCLUSIVE_SAMPLES} samples, a share is not conclusive.",
    "The categories overlap and must not be added up: Cocounit instruments classes while they load, and nested "
    "class loads count once per level.",
    "The test JVMs are added together. JVMs that the tests start are left out.",
    "The database is Cocounit's own H2, never the project's. A test JVM's waits on it, served by Maven's JVM, "
    "count as database time, not disk time. Maven's JVM counts its file waits only.",
    f"Disk and database waits under {WAIT_THRESHOLD_MS} ms are not seen. The disk figure leaves out reads with no "
    "file path, such as a test JVM waiting for Maven's orders.",
    "An antivirus is never named: it only shows as abnormally long reads and writes.",
    "The recordings, kept in logs/recordings, hold machine paths, environment variables and JVM arguments: "
    "check them before sharing them.",
]


def figures(events):
    """Returns the kind of one recording's JVM, None for a JVM a test started, and its counts."""
    def seconds(duration):
        found = DURATION.fullmatch(duration or "")
        if not found:
            raise ValueError(f"not a duration: {duration}")
        hours, minutes, rest = found.groups()
        return int(hours or 0) * 3600 + int(minutes or 0) * 60 + float(rest or 0)

    kind, counts = None, Counter()
    for event in events:
        name, values = event["type"], event["values"]
        stack = values.get("stackTrace") or {}
        # `jfr print --json` writes some frames with a null method.
        types = [frame["method"]["type"] for frame in stack.get("frames") or () if frame and frame.get("method")]
        # Storer.getDriverLoader()'s loader; the project's H2 has another.
        database = any(found.get("name", "").startswith("org/h2/") and (
            (found.get("classLoader") or {}).get("type") or {}).get("name") == "java/net/URLClassLoader"
                       for found in types)
        if name == "jdk.JVMInformation":
            arguments = values.get("javaArguments") or ""
            if "classworlds" in arguments:
                kind = MAVEN_JVM
            elif "surefirebooter" in arguments or "ForkedBooter" in arguments:
                kind = TEST_JVM
        elif name == "jdk.ExecutionSample":
            counts["samples"] += 1
            counts["Cocounit samples"] += any(found.get("name", "").startswith("pro/cyberyon/cocounit/")
                                              for found in types)
            counts["database samples"] += database
            counts["cut stacks"] += bool(stack.get("truncated"))
        elif name == "jdk.ClassLoad":
            counts["class loading"] += seconds(values["duration"])
        elif name == "jdk.GarbageCollection":
            counts["garbage collection"] += seconds(values["sumOfPauses"])
        elif name == "jdk.DataLoss":
            counts["lost data"] += 1
        elif database:
            counts["database sockets" if name.startswith("jdk.Socket") else "database files"] += seconds(
                values["duration"])
        elif name.startswith("jdk.File") and values.get("path"):
            counts["disk"] += seconds(values["duration"])
    return kind, counts


def profile(directory, source, reference, surefire, arguments, environment, phase, tools):
    """Makes the profiled builds of the reference; returns the breakdown as Markdown lines."""
    lines = ["## Where the test time goes", ""]
    jfr = shutil.which("jfr", path=str(Path(environment["JAVA_HOME"], "bin")))
    if not jfr:
        message = ("No profiled build: the JDK of this run has no Flight Recorder (no bin/jfr). "
                   "Name a JDK 8u262 or later with --jdk to see where the test time goes.")
        print(message, flush=True)
        return lines + [message, ""]

    def share(part, samples):
        counted = f"{part} of {samples} samples"
        return f"not conclusive ({counted})" if samples < CONCLUSIVE_SAMPLES else f"{part / samples:.0%} ({counted})"

    work, recordings, settings = directory / "profiled", directory / "logs" / "recordings", directory / "profile.jfc"
    settings.write_text(RECORDING_SETTINGS, encoding="utf-8")
    reading = {name: value for name, value in environment.items() if name != "JAVA_TOOL_OPTIONS"}
    rows = [[label] for label in (
        "Cocounit's code (estimated from samples)", "Database (measured waits, s; estimated from samples)",
        "Class loading (measured, s)", "Garbage collection pauses (measured, s)",
        "Waiting for the disk (measured, s)", "Samples with cut stacks", "Lost data", "Recordings read")]
    for tool in (NONE, "Cocounit"):
        if tool not in tools:
            for row in rows:
                row += ["not profiled: Cocounit not chosen for this run"] * 2
            continue
        folder = folder_name(tool)
        clone_folder, kept, log = work / folder, recordings / folder, directory / "logs" / f"profiled-{folder}.log"
        # Absolute and existing, else JVMs write elsewhere or overwrite.
        kept.mkdir(parents=True)
        clone(source, clone_folder)
        put(clone_folder, reference, tool, surefire)
        options = (f"-XX:StartFlightRecording=disk=true,settings={settings.as_posix()},dumponexit=true,maxsize=0,"
                   f"filename={kept.as_posix()} {environment.get('JAVA_TOOL_OPTIONS', '')}")
        made = build(clone_folder, tool, arguments, {**environment, "JAVA_TOOL_OPTIONS": options.strip()}, log,
                     frozenset(), phase)
        failed = made.verdict == Verdict.FAILED
        print(f"profiled build, {tool}: {outcome(made)}, {len(made.ran)} test classes, {made.seconds:.1f} s"
              + (f": see {log}" if failed else ""), flush=True)
        if failed:
            for row in rows:
                row += [f"not measured ({outcome(made)})"] * 2
            continue
        files, sums, read = sorted(kept.glob("*.jfr")), {}, 0
        for number, recording in enumerate(files):
            output, unread = work / f"{folder}-{number}.json", kept / f"unread-{number}.txt"
            try:
                code, _ = run([jfr, "print", "--json", "--stack-depth", "64", "--events", RECORDED_EVENTS,
                               str(recording)], work, output, reading)
                if code:
                    raise ChildProcessError(f"jfr exited with {code}")
                kind, counts = figures(
                    json.loads(output.read_text(encoding="utf-8", errors="replace"))["recording"]["events"])
            except (OSError, ValueError, KeyError, TypeError, AttributeError, MemoryError) as error:
                where = ""
                if output.exists():
                    shutil.move(output, unread)
                    where = f": see {unread}"
                print(f"profiled build, {tool}: {recording.name} not read ({type(error).__name__}: {error}){where}",
                      flush=True)
                continue
            # A locked file stays; `clean` deletes profiled/ at the end.
            with contextlib.suppress(OSError):
                output.unlink()
            read += 1
            if kind:
                sums[kind] = sums.get(kind, Counter()) + counts
        shutil.rmtree(clone_folder, ignore_errors=True)
        for kind in (TEST_JVM, MAVEN_JVM):
            counts = sums.get(kind, Counter())
            database = counts["database files"] + (counts["database sockets"] if kind == TEST_JVM else 0)
            column = [share(counts["Cocounit samples"], counts["samples"]),
                      f"{seconds_text(database)} s waited; {share(counts['database samples'], counts['samples'])}",
                      *map(seconds_text, (counts["class loading"], counts["garbage collection"], counts["disk"])),
                      counts["cut stacks"] or "none", counts["lost data"] or "none"]
            if kind not in sums:
                print(f"profiled build, {tool}: no readable {kind} recording: see {log}", flush=True)
                column = [f"not measured (no readable {kind} recording)"] * len(column)
            column.append(f"{read} of {len(files)} files" if kind == TEST_JVM else "")
            for row, text in zip(rows, column):
                row.append(text)
    print(f"the recordings in {recordings} hold machine paths, environment variables and JVM arguments: "
          "check them before sharing them", flush=True)
    return (lines + table(["Category", "Without selection, test JVMs", "Without selection, Maven's JVM",
                           "Cocounit, test JVMs", "Cocounit, Maven's JVM"], rows)
            + [f"- {sentence}" for sentence in PROFILE_READING] + [""])


# Replay

def replay(directory, source, reference, changes, surefire, probe_directory, arguments, environment, facts,
           phase="test", rounds=ROUNDS, tools=tuple(TOOLS)):
    """Builds every change with every tool and writes the results as they come; `tools` starts with NONE."""
    forward = changes[0][2] is None
    builds, exposures, previous, not_run = {reference: {}}, {}, {}, set()
    # Forward, an untimed build first fetches what the commit adds.
    prefixes = ["untimed-", ""] if forward else [""]
    if rounds == 1 and not forward:
        # Only a second build shows an unstable test class.
        prefixes = ["", "again-"]
    logs, live, recorded = directory / "logs", directory / "builds", directory / "recorded"
    logs.mkdir()

    def build_commit(folder, commit, tool, step):
        put(folder, commit, tool, surefire)
        log = logs / f"{step}-{folder_name(tool)}.log"
        done = builds[commit].setdefault(tool, [])
        expected = frozenset().union(*(answerable(tool, without) for without in builds[commit][NONE]))
        if tool == NONE and not done:
            refuse_active_tools(folder, arguments, environment, logs / f"{step}-active-profiles.log")
        made = build(folder, tool, arguments, environment, log, expected, phase)
        if commit == reference and tool == NONE and not done:
            not_run.update(made.failed & made.integration)
        done.append(made._replace(ran=made.ran - not_run, failed=made.failed - not_run,
                                  integration=made.integration - not_run))
        print(f"{step}, {tool}: {outcome(done[-1])}, {len(done[-1].ran)} test classes, "
              f"{done[-1].seconds:.1f} s", flush=True)
        if commit == reference and tool == NONE and done[-1].verdict == Verdict.FAILED:
            raise SystemExit(f"the reference commit {reference} does not build without selection: see {log}. "
                             "Give another reference, or the Java version and Maven options it needs.")

    def probe_classes():
        return probe(live / folder_name(NONE), probe_directory, environment, logs / "classes.log")[0]

    for step, parent in (("warm-up", directory / "warm-up"), ("first-run", live)):
        for tool in tools:
            folder = parent / folder_name(tool)
            clone(source, folder)
            build_commit(folder, reference, tool, step)
            if step == "warm-up":
                shutil.rmtree(folder, ignore_errors=True)
            elif rounds > 1 or not forward:
                shutil.copytree(folder, recorded / folder.name, symlinks=True)
    last, last_classes, last_trace = reference, probe_classes(), {}
    clone(source, directory / "trace")

    for number in range(1, rounds + 1):
        if forward and number > 1:
            for tool in tools:
                restore(recorded / folder_name(tool), live / folder_name(tool))
        for index, (_, commit, _) in enumerate(changes, 1):
            step = f"round-{number}-{'change' if forward else 'case'}-{index}"
            state = builds.setdefault(commit, {})
            if any(build.verdict == Verdict.FAILED for build in state.get(NONE, ())):
                continue
            for prefix in prefixes:
                if not forward:
                    restore(recorded / folder_name(NONE), live / folder_name(NONE))
                build_commit(live / folder_name(NONE), commit, NONE, prefix + step)
                if state[NONE][-1].verdict == Verdict.FAILED:
                    break
            if state[NONE][-1].verdict != Verdict.FAILED:
                if commit not in exposures:
                    classes = probe_classes()
                    if last not in last_trace:
                        last_trace = {last: trace(directory / "trace", last, surefire, probe_directory, arguments,
                                                  environment, logs / f"trace-{last[:9]}.log", phase)}
                    exposures[commit] = exposure(last_classes, classes, changed_lines(source, last, commit),
                                                 last_trace[last], state[NONE][-1].ran)
                    previous[commit] = last
                    if forward:
                        last, last_classes = commit, classes
                for tool in tools[1:]:
                    if not forward:
                        restore(recorded / folder_name(tool), live / folder_name(tool))
                    build_commit(live / folder_name(tool), commit, tool, step)
            write_results(directory, facts, changes, builds, exposures, previous, rounds, not_run)
    breakdown = profile(directory, source, reference, surefire, arguments, environment, phase, tools)
    write_results(directory, facts, changes, builds, exposures, previous, rounds, not_run, breakdown)


# Command line

def without_path(option):
    """A Maven option as the results show it: they name no path of the machine."""
    if "/" not in option and "\\" not in option:
        return option
    key, equals, _ = option.partition("=")
    return f"{key}=<path>" if equals and "/" not in key and "\\" not in key else "<path>"


def environment_facts(version_text, java):
    """The versions of `mvnw -v`, without its paths, and the machine."""
    maven_version = re.search(r"Apache Maven (\S+)", version_text)
    vendor = re.search(r"Java version: ([^,\n]+), vendor: ([^,\n]+)", version_text)
    return [("Maven", maven_version[1] if maven_version else "unknown"),
            ("Java", f"{vendor[1]}, {vendor[2].strip()}" if vendor else str(java)),
            ("Machine", f"{platform.system()} {platform.release()}, {platform.processor() or platform.machine()}, "
                        f"{os.cpu_count()} processors")]


def parse_arguments(arguments, now=datetime.datetime.now):
    parser = argparse.ArgumentParser(description="Compare test selection tools on replayed commits.")
    parser.add_argument("directory", type=Path, nargs="?",
                        help="new or empty folder for the results, outside the checkout or under bench/target "
                             "(default: bench/target/<project>-<date-time>)")
    parser.add_argument("--project", choices=PROJECTS, help="pinned project to replay (default: commons-lang)")
    parser.add_argument("--tool", action="append", choices=list(TOOLS)[1:],
                        help="tool to compare, repeatable (default: all)")
    parser.add_argument("--repository", help="Git repository of the project to replay forward")
    parser.add_argument("--reference", help="commit the replay starts from")
    parser.add_argument("--branch", help="branch replayed up to its head")
    parser.add_argument("--jdk", default=os.environ.get("JAVA_HOME"), help="JDK of every build (default: JAVA_HOME)")
    parser.add_argument("--surefire", help="Surefire version (default: the project's own)")
    parser.add_argument("--maven-option", action="append", default=[],
                        help="option of every build, repeatable: --maven-option=-Pname")
    parser.add_argument("--rounds", type=int, help="times every change is built with every tool (default: 3 for "
                                                   "commons-lang, 1 for the other replays)")
    parser.add_argument("--cocounit", metavar="VERSION",
                        help=f"Cocounit version to measure (default: {TOOLS['Cocounit'][-1]})")
    parser.add_argument("--cocounit-repository", type=Path, metavar="FOLDER",
                        help="Maven repository folder that holds this version, for an unpublished build")
    options = parser.parse_args(arguments)
    if options.rounds is not None and options.rounds < 1:
        parser.error(f"--rounds {options.rounds}: give a whole number from 1 up")
    if options.cocounit is not None and not re.fullmatch(r"(?!.*-[0-9]{8}[.][0-9]{6}-[0-9]+$)[0-9][A-Za-z0-9._-]*",
                                                         options.cocounit):
        parser.error(f"--cocounit {options.cocounit!r}: give a version such as 2.1.1 or 2.2.0-SNAPSHOT, "
                     "without a range, a keyword or a snapshot's date")
    if options.cocounit_repository and not options.cocounit:
        parser.error("--cocounit-repository needs --cocounit: name the version to take from this folder")
    if options.cocounit and options.cocounit.endswith("-SNAPSHOT") and not options.cocounit_repository:
        parser.error(f"--cocounit {options.cocounit}: a snapshot can change during the replay, "
                     "name the Maven repository folder that holds it with --cocounit-repository")
    forward = (options.repository, options.reference, options.branch)
    if any(forward) and not all(forward):
        parser.error("--repository, --reference and --branch go together")
    if options.project and options.repository:
        parser.error("--project replays a pinned project: leave it out to replay --repository")
    if not options.repository:
        options.project = options.project or "commons-lang"
    if options.repository and "://" in options.repository:
        address = urlsplit(options.repository)
        if address.password or (address.username and address.scheme != "ssh"):
            parser.error("--repository holds credentials, which the replayed builds could read: remove them")
    defaulted = options.directory is None
    work = ROOT / "bench" / "target"
    options.directory = (options.directory
                         or work / f"{options.project or 'repository'}-{now():%Y%m%d-%H%M%S}").resolve()
    if options.directory.is_relative_to(ROOT) and not options.directory.is_relative_to(work):
        parser.error(f"{options.directory} is inside the checkout: name a folder outside {ROOT} or under {work}")
    if re.search(r"[\s,]", str(options.directory)):
        parser.error(f"{options.directory} holds a space or a comma: the agents of Cocounit and Ekstazi cannot load "
                     "from a space, and the recording options of the profiled builds split on a comma: "
                     "name a folder without one")
    if options.directory.exists() and (not options.directory.is_dir() or any(options.directory.iterdir())):
        parser.error(f"{options.directory} is not an empty folder: name a new one")
    if defaulted:
        try:
            import winreg
            with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r"SYSTEM\CurrentControlSet\Control\FileSystem") as key:
                long_paths = winreg.QueryValueEx(key, "LongPathsEnabled")[0] == 1
        except ImportError:  # not Windows: no 260-character limit
            long_paths = True
        except OSError:  # a missing value or a failed read counts as off
            long_paths = False
        if not long_paths:
            parser.error("Windows long paths are off (LongPathsEnabled is not 1): report paths in the clones of "
                         f"{options.directory} can pass 260 characters, so the run would likely fail after the "
                         "reference build. Turn LongPathsEnabled on (needs administrator rights), or rerun with "
                         "a short folder as the directory argument, for example at a drive root: C:\\bench")
    if not options.jdk:
        parser.error("no JDK: name one with --jdk or JAVA_HOME")
    options.jdk = Path(options.jdk).resolve()
    options.java = java_version(options.jdk)
    if not options.repository:
        needed = PROJECTS[options.project].java
        if options.java != needed:
            parser.error(f"{options.project} needs a JDK {needed}, not Java {options.java}: "
                         "name one with --jdk or JAVA_HOME")
    return options


def cocounit_files(repository, version):
    """The files that make one Cocounit build in a Maven repository folder."""
    files = []
    for artifact, extensions in (("cocounit-parent", ["pom"]), ("cocounit-core", ["pom", "jar"]),
                                 ("cocounit-maven-plugin", ["pom", "jar"])):
        folder = repository / "pro" / "cyberyon" / "cocounit" / artifact / version
        files += [folder / f"{artifact}-{version}.{extension}" for extension in extensions]
        if version.endswith("-SNAPSHOT"):
            files.append(folder / "maven-metadata-local.xml")
    return files


def clean(directory):
    """Deletes all but `KEPT` from `directory`, names on stderr what stays; never raises."""
    def retry(function, path, _):
        if function not in (os.unlink, os.rmdir):
            return
        try:
            # Git writes its objects read-only, which Windows will not delete.
            if not os.path.islink(path):
                os.chmod(path, os.stat(path).st_mode | stat.S_IWRITE)
            function(path)
        except OSError:
            pass

    handler = {"onexc": retry} if sys.version_info >= (3, 12) else {"onerror": retry}
    for entry in directory.iterdir():
        if entry.name in KEPT:
            continue
        if entry.is_dir() and not entry.is_symlink():
            shutil.rmtree(entry, **handler)
        else:
            retry(os.unlink, entry, None)
    left = []
    for folder, folders, names in os.walk(directory):
        if Path(folder) == directory:
            folders[:] = [name for name in folders if name not in KEPT]
            names = [name for name in names if name not in KEPT]
        left += [os.path.join(folder, name) for name in names]
    if left:
        print(f"could not delete: {', '.join(left)}", file=sys.stderr)


def main(arguments=None):
    options = parse_arguments(arguments)
    directory, forward = options.directory, bool(options.repository)
    directory.mkdir(parents=True, exist_ok=True)
    print(f"work folder: {directory}")
    try:
        local_repository = directory / "repository"
        if options.cocounit:
            TOOLS["Cocounit"] = cocounit_row(options.cocounit)
        cocounit_version = TOOLS["Cocounit"][-1]
        if options.cocounit_repository:
            for chosen, copied in zip(cocounit_files(options.cocounit_repository, cocounit_version),
                                      cocounit_files(local_repository, cocounit_version)):
                try:
                    content = chosen.read_bytes()
                except OSError as error:
                    raise SystemExit(f"Cocounit {cocounit_version} is not complete in {options.cocounit_repository} "
                                     f"({error}): install it there with Maven, then name a new result folder"
                                     ) from error
                if chosen.suffix == ".xml":
                    # Maven prefers a later snapshot from a declared repository.
                    content = re.sub(rb"(pdated>)\d+", rb"\g<1>99991231235959", content)
                copied.parent.mkdir(parents=True, exist_ok=True)
                copied.write_bytes(content)
        source, probe_directory = directory / "source", directory / "probe"
        project = None if forward else PROJECTS[options.project]
        repository = project.repository if project else options.repository
        git(".", "clone", "-q", "--no-checkout", "--", repository, str(source))
        if project:
            reference, changes = project.commit, reversed_commits(source, project.commit, project.changes)
            surefire, mirrored = options.surefire or project.surefire, project.mirrored
            phase, rounds = project.phase, options.rounds or project.rounds
            project_options = project.options + options.maven_option
            repeated = "1 round, two builds without selection for each change" if rounds == 1 else f"{rounds} rounds"
            replayed = f"reverse, {len(changes)} changes one at a time, {repeated}"
        else:
            reference, changes = first_parent_commits(source, options.reference, options.branch)
            surefire, mirrored = options.surefire, ""
            phase, rounds, project_options = "test", options.rounds or 1, options.maven_option
            replayed = (f"forward, {len(changes)} commits of {options.branch}, "
                        f"{rounds} {'round' if rounds == 1 else 'rounds'}")
        tools = [tool for tool in TOOLS if tool == NONE or not options.tool or tool in options.tool]

        settings = directory / "settings.xml"
        settings.write_text(f"<settings><mirrors><mirror><id>central-mirror</id><mirrorOf>{mirrored}</mirrorOf>"
                            f"<url>{MAVEN_CENTRAL}</url></mirror></mirrors></settings>\n" if mirrored
                            else "<settings/>\n", encoding="utf-8")
        shared = ["-B", "-ntp", "-s", str(settings), f"-Dmaven.repo.local={local_repository}"]
        environment = build_environment(options.jdk, options.java)
        version_log, probe_log = directory / "maven-version.log", directory / "probe.log"
        maven(directory, version_log, environment, "-v")
        shutil.copytree(ROOT / "bench" / "probe", probe_directory, ignore=shutil.ignore_patterns("target"))
        # Other options, such as -pl, would break the probe.
        global_settings = [option for option in options.maven_option if option.startswith("--global-settings=")]
        if maven(probe_directory, probe_log, environment, *shared, *global_settings, "compile",
                 "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:get",
                 f"-Dartifact=pro.cyberyon.cocounit:cocounit-maven-plugin:{cocounit_version}")[0]:
            raise SystemExit(f"Maven cannot find Cocounit {cocounit_version} or build the probe: see {probe_log}")
        cocounit_digest = hashlib.sha256(b"".join(
            file.read_bytes() for file in cocounit_files(local_repository, cocounit_version) if file.suffix != ".xml"))

        facts = [("Replay", replayed),
                 ("Project", repository if repository.startswith(("https://", "ssh://"))
                  else "not shown (local path or other address)"),
                 ("Reference commit", reference),
                 *([("Head commit", changes[-1][1])] if forward else []),
                 ("Surefire", surefire or "the project's own"),
                 ("Maven options", " ".join(map(without_path, project_options)) or "none"),
                 ("Maven settings", f"repository {mirrored} mirrored by {MAVEN_CENTRAL}" if mirrored else "none"),
                 *([] if forward else [("Test order", "alphabetical")]),
                 ("Incremental compilation", "the project's own, the same for every tool"),
                 ("Tools", ", ".join(f"{tool} {TOOLS[tool][-1]}" for tool in tools[1:])),
                 *([("Cocounit build", f"{cocounit_version}, SHA-256 {cocounit_digest.hexdigest()[:12]}")]
                   if "Cocounit" in tools else []),
                 ("Execution trace", "JaCoCo " + trace_agent(probe_directory).name.split("-")[1]),
                 *environment_facts(read_log(version_log), options.java)]
        replay(directory, source, reference, changes, surefire, probe_directory,
               [*shared, "-Dmaven.test.failure.ignore=true", "-Dsurefire.runOrder=alphabetical",
                "-Dfailsafe.runOrder=alphabetical", "-Djacoco.skip=true", *project_options], environment, facts,
               phase=phase, rounds=rounds, tools=tools)
        print(f"results: {directory / 'results.md'}")
    finally:
        clean(directory)


if __name__ == "__main__":
    main()
