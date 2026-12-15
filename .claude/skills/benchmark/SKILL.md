---
name: benchmark
description: Prepare and run Cocounit benchmarks on a Maven project, compare selection with a full test run, and report performance and correctness limits.
---

# Cocounit benchmark

Use this skill to measure Cocounit on a Maven project or compare test
selection tools. The existing harness is `bench/bench.py`; its options
and baseline behavior are described in the README's "Compare with other
tools" section. Its work folder is optional: by default it is a dated
folder under `bench/target`. On Windows, `LongPathsEnabled` still comes
first, since that default path is long. Turning it on needs administrator
rights; without them, name a short work folder, for example at a drive
root (`C:\bench`): with the setting off, the bench refuses its default
folder.

## 1. Define scope and protect data

- Agree with the user on the project, reference and branch to replay,
  modules, tools, unit and integration tests, coverage, time constraints
  and scenarios. Do not assume a local build represents CI.
- Record Git status and identify processes that may use the same files or
  databases. Use an isolated clone or worktree; preserve existing
  modifications, caches and databases. A worktree shares Git metadata:
  do not rewrite the user's refs.
- The harness runs Maven code with the user's permissions. Check that the
  project is authorized to run, including its scripts, network access,
  databases and external services. Use test data and isolated services;
  do not run destructive operations.
- Keep private sources, logs, reports, databases, paths and credentials
  local. Do not send data to an external service or publish a report
  without permission and content review. Never copy credentials into
  command-line arguments or reports.
- Check the JDK, Maven, Python, Git, disk space, repositories and test
  prerequisites. On Windows, check path lengths. Estimate the number of
  builds and their cost before starting a long run.

## 2. Design scenarios

Choose a limited, representative set for the project:

| Scenario | Purpose |
|---|---|
| Initial collection, then no change | Measure the initial cost and the warm-cache floor. |
| A localized business class, then a widely shared class | Observe how coupling affects selection. |
| A changed test or shared fixture | Check test-related dependencies. |
| Tracked and untracked resources, including SQL where relevant | Check selection and distinguish CI fallback from Cocounit's tracking. |
| A controlled regression on an executed line | Compare failures with and without selection. |
| An object or context shared between test classes | Examine behavior after a full collection, within the version's limits. |

For each scenario, state the exact change, expected behavior, witness tests
and verification method. A comment or unused method measures a reaction
to a file change, not regression detection. Identify tests that already
fail without a change, are flaky or do not run; exclude them from
correctness judgments and explain why.

### Find the classes and write the changes

Do this yourself; do not ask the user to name classes.

1. **Find candidates** in the main sources: a class that few test classes
   reach and one that many reach, in different modules when there are
   several. Count from the sources, or from a coverage report of a full
   run, never from Cocounit's own selection: it is what you measure.
2. **Pick a line** that a passing test executes and whose result it
   checks. Skip generated code, constants, and code that writes to an
   external service or deletes data.
3. **Show the user one plan**: per class, the line, both changes, the
   witness tests and the number of builds. Ask once for permission to
   create all the commits, on a dedicated local branch of the isolated
   clone. Never push it.
4. **Write three commits per class**, one change each:

| Commit | Change | Expected |
|---|---|---|
| Harmless | Rewrite the line with the same behavior but other bytecode, such as a local variable for a result. | Every test passes; the witness tests run. |
| Faulty | Throw on that line: `if (true) throw new IllegalStateException("bench"); <the line>`. A bare `throw` before other code does not compile. | The witness tests fail without selection, and with it. |
| Repair | Restore the line as in the harmless commit. | Every test passes again. |

- Edit the existing line in place: the harness cannot judge a line that
  is only added, and reports it as not observable.
- Keep the repair in a commit of its own: the harness sets apart the test
  classes that already failed in the commit before.
- Before the long run, build each state once without selection. If the
  harmless change breaks a test, or no test fails on the faulty one,
  choose another line. An exception that the code catches proves nothing.
- A wrong value in place of the exception is a second, quieter fault:
  add it when a test checks the result.

Do not commit or push to the target repository without an explicit
request.

## 3. Run and compare

1. Record the versions of Cocounit, the tools, JDK, Maven and project,
   commands, profiles and modules; note the machine, caches and collection
   conditions.
2. Check that the full scenario without selection builds and produces
   usable test reports. Keep logs, including when a build fails.
3. Use the options the harness actually supports. For a custom project,
   it replays commits after `--reference` through `--branch` and uses the
   `test` phase: do not claim integration-test or CI pipeline coverage
   unless it was actually exercised.
4. If the harness rejects the POM or cannot reproduce essential
   configuration, report the limitation. Document any local adaptation,
   preserve it with the results and do not present it as an official
   feature. Keep profiles, versions, options, initial state and resources
   equivalent between comparisons; isolate the effect of selection from
   other differences.
5. For each change, compare executed classes and failures with the
   no-selection baseline. A test that fails without selection but is
   skipped with selection is a confirmed miss for that scenario. A test
   executing changed code without failing is only a signal to investigate,
   not proof of incorrect selection.
6. Repeat measurements with `--rounds`, on as stable a machine as
   possible. To compare two Cocounit builds, run the harness twice with the
   same options and two result folders, changing only `--cocounit` and
   `--cocounit-repository`. Report the number of measurements, median and range;
   do not present a single measurement as a trend. Separate initial,
   warm-cache and changed-build times.
7. Measure the actual pipeline separately if requested: cache, compilation,
   selection, unit tests, integration tests, coverage and any analysis.
   A simulated `forceall` does not validate the CI script or its cache.
8. To explain a first-run time, read "Where the test time goes" in
   `results.md`. It comes from the two profiled builds the harness always
   makes after its timed builds: a first run without selection, then one
   with Cocounit, recorded by Flight Recorder. Quote a measured figure in
   seconds and an estimated one with its sample count; a figure marked
   "not conclusive" or "not measured" proves nothing. The categories
   overlap: never add them up. The recordings in `logs/recordings/` hold
   machine paths, environment variables and JVM arguments: keep them
   local.

## 4. Report

Write a report in the language requested by the user, with context and
versions, scenarios, commands and adaptations, raw times and repetition
count, classes and tests run, observed failures and omissions, database
sizes and state, and limitations. Compare times only to an equivalent
baseline; distinguish test classes, test methods and test duration.
Identify steps not run, partial coverage and uncertainty. Do not infer a
general absence of false negatives from a sample.

Keep artifacts in the agreed locations. The harness deletes its own
clones, builds and Maven repository when a run ends, and keeps the
results and logs. Clean up only other temporary files created for the
run, after checking their paths; never delete existing data or work.
