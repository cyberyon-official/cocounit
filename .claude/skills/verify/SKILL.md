---
name: verify
description: Launch pack of cocounit — how to build the plugin, drive it on a sample Maven project, probe the selection and clean up, per loop slot. Read before any QA, e2e run or local launch of the app.
---

# Launch pack — cocounit

Authoritative for `/loop-issues` (Step 0, QA launch pack) and for `qa`.
Every missing value is a line to add in the next lot. `<s>` = slot
number (1, 2…); slot 0 is kept for repairing the default branch.

Cocounit is a Maven plugin and a Java agent: there is no server, no
database and no port. "Launching the app" means installing the plugin in
the local Maven repository and running Maven twice on a sample project.

## Prerequisites

- A JDK (8 to 25); no Maven install: the wrapper (`./mvnw`; `mvnw.cmd` from Windows `cmd`) downloads the pinned Maven 3.9 on first run.
- `JAVA_TOOL_OPTIONS` for every Maven run, as `.github/workflows/build.yml` sets it:
  - Java 8: unset;
  - Java 11 to 17, and 24+: `-Djdk.attach.allowAttachSelf=true`;
  - Java 18 to 23: `-Djdk.attach.allowAttachSelf=true -Djava.security.manager=allow`.

## Gates

- Merge gate: `python3 ci/check.py`
- Command that merges a lot into the integration branch: `git merge --no-ff <lot branch>`
- Certifying gate (status posted on a pushed sha): GitHub Actions workflow `Build`, checks `Java 8`, `Java 11`, `Java 17`, `Java 21`, `Java 25`; and workflow `ci`, check `check`.
- Lint scope: none (no linter in the build).

## Slot

- Disk threshold (GB): 20
- Test clone sweep command: `-` (the Maven plugin ITs run their sample projects in `cocounit-maven-plugin-it/target/test-classes/`, removed by `./mvnw clean`)
- Test clone pattern: none
- Stale-schema signal (regex on the gate output): none
- Slot database recreation: none
- Slot env block (`KEY=value`, `<s>` substituted):

```
MAVEN_OPTS=-Dmaven.repo.local=<HOME>/.m2/slots/<s>/repository
JAVA_TOOL_OPTIONS=-Djdk.attach.allowAttachSelf=true
```

Each slot needs its own local repository: `./mvnw install` writes
`pro.cyberyon.cocounit:*:1.0.0-SNAPSHOT` there, and the ITs start child
Maven processes that resolve the plugin from it. The child processes
inherit `MAVEN_OPTS`, so a shared `~/.m2` lets one slot test another
slot's build.

## QA stack

- Database preparation: none
- Versioned seed recipe: the sample projects in `cocounit-maven-plugin-it/src/test/resources/<name>/` (each has a `README.txt` saying what it checks). Default: `junit5-jupiter` (`ATest` depends on `A`, `BTest` on `B`).
- Launch:
  1. Build and install the plugin: `./mvnw -B -ntp install` from the repo root (runs every test; about the length of a CI job).
  2. Copy the sample project out of the tree: `cp -r cocounit-maven-plugin-it/src/test/resources/junit5-jupiter <scratch>/qa-<s>`.
  3. First run, which runs every test and records dependencies: `<repo>/mvnw -B -ntp -f <scratch>/qa-<s>/pom.xml test`.
- Ports per slot: none
- Ready when: the first run logs `Cocounit: no dependencies collected yet, all tests are run.`, passes, and leaves `<scratch>/qa-<s>/.cocounit/` with one dependency file per test class.
- Dependency probes (`<dependency>=<command>`): `jdk=java -version`, `maven=./mvnw -v`
- Dev sign-in: none
- Report directory: `<scratch>/qa-<s>/target/` (`cocounit-selection.txt`, `surefire-reports/`)

## Drive

The probes that show selection works, on the copied project:

1. **Nothing changed:** run `<repo>/mvnw -B -ntp test` again. Expected: the log says `Cocounit: 0 affected test classes to run`, and every class is `skipped` in `target/cocounit-selection.txt`.
2. **One class changed:** edit a method body of `src/main/java/p/A.java`, then run again. Expected: `affected p.ATest` and `skipped p.BTest`; Surefire runs only `ATest`.
3. **Debug info only:** change only a comment in `B.java`. Expected: nothing is affected, because checksums ignore debug info.
4. **Escape hatches:** `-Dcocounit.forceall=true` runs every test; `<repo>/mvnw cocounit:clean` removes `.cocounit/`, so the next run executes everything.

For a probe on another stack (JUnit 4, Failsafe, Mockito, parallel,
modules, method selection), use the matching sample project; its
`*IT.java` in `cocounit-maven-plugin-it/src/test/java` gives the expected
number of tests run at each step.

A single IT, after one full `install`:
`./mvnw -B -ntp -pl cocounit-maven-plugin-it verify -Dtest=<Name>IT`.

## Stop

Nothing keeps running. Delete `<scratch>/qa-<s>`; delete
`<HOME>/.m2/slots/<s>` when the slot is released.
