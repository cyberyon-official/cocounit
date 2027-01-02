<p align="center">
  <img src="cocounit.jpg" alt="Cocounit — Select. Optimize. Build." width="320">
</p>

<p align="center">
  <a href="https://cocounit.dev">Website</a> ·
  <a href="https://cocounit.dev/get-started">Get started</a> ·
  <a href="https://cocounit.dev/benchmarks">Benchmarks</a>
</p>

Cocounit
========

Cocounit speeds up Java builds with **Regression Test Selection
(RTS)**: it records which classes and files each test class depends
on, and after a change it only runs the tests that may be affected.
It integrates with Maven (Surefire and Failsafe) and supports JUnit 3,
4, 5, and 6.

Cocounit is a fork of [Ekstazi](https://github.com/gliga/ekstazi) by
Milos Gligoric, Lamyaa Eloussi, and Darko Marinov (see
[Credits](#credits)).  It adds support for JUnit 5/6 (JUnit Platform),
Surefire 3.x, and class files of recent Java versions (tested up to
Java 25).

## Use

Add the plugin to your build and run `mvn test` (or `mvn verify`) as
usual: the first run executes all tests, the next ones only the tests
affected by the changes. The plugin is on Maven Central: no repository
to add.

```xml
<plugin>
  <groupId>pro.cyberyon.cocounit</groupId>
  <artifactId>cocounit-maven-plugin</artifactId>
  <version>${cocounitVersion}</version>
  <executions>
    <execution>
      <id>cocounit</id>
      <goals><goal>select</goal></goals>
    </execution>
  </executions>
</plugin>
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-surefire-plugin</artifactId>
  <version>3.5.2</version>
</plugin>
```

By default, maven-compiler-plugin recompiles the whole module on any
change: this is the safe setting for selection.  Setting
`useIncrementalCompilation` to `false` (the name is inverted), or
passing `-Dmaven.compiler.useIncrementalCompilation=false`, is optional
and only speeds up the build: the compiler then recompiles only the
changed sources.  The dependents of a changed class (inlined constants,
changed signatures, across modules) may keep stale bytecode, so their
tests may be skipped: run `mvn clean` after such a change.  In this mode,
`select` warns once per module.  A second warning names each constant
(`static final` primitive or `String`) of the module's own classes whose
value or type changed, or that was removed, since the last build in this
mode: the classes that use it may still hold the old value until
`mvn clean`.  It shows once, on the build that sees the change.  A build
with `maven.test.skip` compares no constant.  To compare constants, a
module without tests that defines some gets a database too.

Dependencies are stored in `cocounit.mv.db`, beside each module's
`pom.xml`, and settings in the `.cocounit` directory (see
[Database](#database)).  Keep `cocounit.mv.db` and `cocounit.lock.db` out
of version control.

| Parameter (property) | Default | Description |
| -------------------- | ------- | ----------- |
| `skipme` (`cocounit.skipme`) | `false` | Do not use Cocounit (run tests normally). |
| `forceall` (`cocounit.forceall`) | `false` | Run all tests (dependencies are still collected). |
| `forcefailing` (`cocounit.forcefailing`) | `false` | Also run tests that failed last time, even if not affected. |
| `methodselection` (`cocounit.methodselection`) | `false` | Experimental: select JUnit 5+ test methods (see below). |
| `deferredrecording` (`cocounit.deferredrecording`) | `false` | Start the next test class before the previous one is recorded: the checksums of its class files and its save move to the background. A test class left unsaved, e.g. by a killed test JVM, runs again at the next build. Gains nothing with `reuseForks=false`. |
| `tracking` (`cocounit.tracking`) | | Extensions of the files to record when tests read them, so a test runs again when one of them changes (see [File dependencies](#file-dependencies)). |
| `parentdir` (`cocounit.parentdir`) | `${basedir}` | Parent of the `.cocounit` directory, and folder of `cocounit.mv.db`. |
| `xargs` (`cocounit.xargs`) | | Additional options of the selection and the test JVMs, e.g. `hash.algorithm=MD5,debug=true`. They override the parameters. |

These parameters are the only configuration.  To set a default for all
your projects, set the property in `~/.m2/settings.xml`.  For example,
to always rerun failing tests:

```xml
<settings>
  <profiles>
    <profile>
      <id>cocounit</id>
      <properties>
        <cocounit.forcefailing>true</cocounit.forcefailing>
      </properties>
    </profile>
  </profiles>
  <activeProfiles>
    <activeProfile>cocounit</activeProfile>
  </activeProfiles>
</settings>
```

A value in the `<configuration>` of the plugin overrides the property.

`mvn cocounit:clean` removes the collected dependencies (all tests run
next time): the database and H2's files beside it (lock, trace, temp),
unless another build holds the database.  It leaves in place a
directory at the database path and a file it may not delete, and says
so.  It also keeps a read-only database and a database another program
may hold open or it may not read, and warns when it cannot list the
module directory.

### Selection report

Each run logs a summary of the selection, e.g.:

```
[INFO] Cocounit: 1 affected test class to run, 12 test classes not affected (skipped).
```

and writes `target/cocounit-selection.txt`, which lists the test
classes with collected dependencies and their status (`affected`,
`failing` when forced by `forcefailing`, or `skipped`):

```
affected p.ATest
skipped p.BTest
```

Test classes without collected dependencies (e.g., new ones) always
run and are not listed.  A deleted or renamed test class is not
listed under its former name, unless the module has no test class
left.  Run Maven with `-X` to also log the list.

The selection runs before `package`, so it compares a class recorded in
a jar of the build directory with the compiled class.  A class that only
the jar holds (e.g., of a shaded library) makes its test class
`affected`; the test JVM then skips the test class if nothing changed.

A test class is also `affected` when the build now takes a class it
used from a jar with other content (e.g., another version of a library),
or no longer finds that class.  When the test JVM's class path is not
the project's (e.g., Surefire's `additionalClasspathElements` or
`classesDirectory`), its test classes can be `affected` at every build;
the test JVM then skips them in the same way.

A test that loads a class by name does not run again when a library
brings that class, if Cocounit has only seen the test without it.
`-Dcocounit.forceall=true` runs it.

### Database

Each module has one H2 database, `cocounit.mv.db`.  It stays valid when
the project or the local Maven repository moves, e.g. in a CI cache.  The
H2 Shell of `h2-2.2.224.jar`, the H2 version that Cocounit uses, can
query it while no build runs:

```
java -cp h2-2.2.224.jar org.h2.tools.Shell -url "jdbc:h2:file:./cocounit;NON_KEYWORDS=VALUE" -user "" -password ""
```

For example, to list the test classes that depend on `p.Shared`:

```sql
SELECT DISTINCT Test.className
FROM Test
JOIN Dependency ON Dependency.testId = Test.id
JOIN Checksum ON Checksum.id = Dependency.checksumId
JOIN File ON File.id = Checksum.fileId
JOIN Segment ON Segment.id = File.segmentId
WHERE Segment.name = 'p' AND File.name = 'Shared.class'
ORDER BY Test.className;
```

`Segment.name` is the last part of the package.

When Cocounit cannot use the database, it prints a warning and runs the
tests whose dependencies it cannot read.  Possible causes:

- another program holds the database open: close that program;
- the database is read-only (the read-only attribute, or a permission
  entry denying write): Cocounit leaves it unchanged, and
  `cocounit:clean` keeps it; clear the attribute or remove the entry to
  select tests again, or to let `cocounit:clean` delete it;
- the database cannot be read (a permission entry denying read, or a
  link at its path that leads nowhere): Cocounit leaves it in place;
  remove the entry or the link to select tests again;
- a directory is at the database path: Cocounit leaves it in place, and
  every test runs; remove or move it to select tests again;
- the module directory refuses new files (a permission entry denying file
  creation), so H2 cannot write its lock file: Cocounit creates nothing
  there; allow file creation to select tests again;
- the lock file `cocounit.lock.db` cannot be read (a permission entry
  denying read): Cocounit leaves it in place; remove the entry, or the
  file while no build runs, to select tests again;
- a recorded dependency has no checksum: every test runs at each build;
  run `mvn cocounit:clean`, and the next build records everything again;
- the path of the module holds a `;`, which H2 reads as a setting.

A damaged database, or one written by another H2 version, is deleted
with a warning, and all tests run as on a first build.

Cocounit needs the `java.sql` module, which some reduced Java runtimes lack.

### GitLab CI

With the GitLab cache, a new merge request starts from the databases of
its target branch, here `develop`.  Its first pipeline then runs only the
tests that its changes affect, instead of all of them:

```yaml
test:
  script:
    - ./mvnw verify
  cache:
    key: cocounit-$CI_COMMIT_REF_SLUG
    fallback_keys:
      - cocounit-develop
    paths:
      - "**/cocounit.mv.db"
```

- Run this job on `develop` too: it fills the cache that merge requests
  start from.
- Runners on several machines need a
  [distributed cache](https://docs.gitlab.com/runner/configuration/autoscale/#distributed-runners-caching).
- If `develop` is a protected branch, most merge requests cannot read its
  cache until you clear "Use separate caches for protected branches" in
  the CI/CD settings.  Every developer can then also change the cache of
  `develop`: do it only if you trust them all.
- If the job passes despite failing tests (`testFailureIgnore`), set
  `forcefailing`.  Otherwise, tests that failed on `develop` can be
  skipped in the merge request.

### Statistics

After a test run, `mvn cocounit:statistics` in the root project prints,
for all modules:

- the 10 classes that the most test classes depend on: changing them
  reruns the most tests;
- the 10 classes changed by the most commits of the current branch.

Add `-Dcocounit.commit=<commit>` or `-Dcocounit.branch=<branch>` to also
list the classes that a commit or a branch changed, each with the test
classes that depend on it now.

When the root POM does not declare the plugin, use its full name:
`mvn pro.cyberyon.cocounit:cocounit-maven-plugin:statistics`.

A branch is compared with the default branch, `origin/HEAD`.  If Git does
not know it, run `git remote set-head origin --auto`, or, without a
remote, `git symbolic-ref refs/remotes/origin/HEAD refs/heads/main`.

The Git lists read the Java files committed or added under the root
project, and a shallow clone has only part of the commits.  They list
only classes whose declaration starts its line.

### File dependencies

By default, only classes are dependencies.  To also run a test again
when a data file it reads changes, list the extensions of these files:

```xml
<configuration>
  <tracking>
    <extension>json</extension>
    <extension>xml</extension>
  </tracking>
</configuration>
```

or use `-Dcocounit.tracking=json,xml`.  Leave out files that tests write
(e.g., logs): they change at each run.  Changing the list runs all
tests once.

Cocounit installs a SecurityManager in the test JVM for this: on Java 18
to 23, add `-Djava.security.manager=allow` to the `argLine` of Surefire;
from Java 24 (JEP 486), remove `tracking`.  When the SecurityManager cannot
be installed, the build fails.

### Java

On Java 11+, Cocounit attaches its agent to the Maven JVM, which
requires:

```
JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true" mvn ...
```

Cocounit instruments class files up to the newest version supported by
the ASM release it embeds (`asm.version` in `cocounit-core/pom.xml`).
Classes that cannot be instrumented are considered dependencies of all
tests run after they are loaded, so tests are never skipped because of
them.

Agents that retransform classes, such as Mockito's inline mock maker
(the default since Mockito 5), are supported: retransformed classes
keep their probes.  Mockito does not run the constructors of mocks, so
every class mocked by Mockito (and every class instantiated by
Objenesis) is a dependency of the running test, with its superclasses
and interfaces: real methods may be called on mocks and spies.

### JUnit 5 (and JUnit 6)

Tests run on the JUnit Platform (JUnit Jupiter 5.x and 6.x) are
supported with the Surefire JUnit Platform provider (Surefire 2.22.0
or newer, including 3.x).  No extra configuration is needed.

The Cocounit agent jar registers (via `ServiceLoader`) a
`TestExecutionListener`, which collects the dependencies of each test
class, and a `PostDiscoveryFilter`, which removes the test classes
that are not affected by the changes (non-affected classes are also
excluded by Surefire).  Both are inactive unless the Cocounit agent is
running.

* Selection is done per test class; `@Nested` classes are part of
  their enclosing class.  Dependencies used while a class is prepared
  (e.g., extensions declared with `@ExtendWith`, class-level
  conditions) belong to the class.
* JUnit 4 tests run by the JUnit Vintage engine are handled by the
  JUnit 4 support; classes in a `@Suite` are tracked individually.
* The `PostDiscoveryFilter` matters when Surefire excludes are
  ignored (e.g., with `-Dtest=...`).  JUnit 5.7+ registers it via
  `ServiceLoader`; for older versions, Cocounit adds it to the
  discovery request when the request is built.
* Dependencies are collected per JVM, so they cannot be attributed
  precisely to test classes that run concurrently.  When Jupiter
  parallel execution is enabled (or a class starts while another is
  running), Cocounit switches to a safe mode: each test class gets all
  dependencies collected in the JVM until it finishes, so no affected
  test is skipped, but fewer tests are skipped.  To run test classes
  in parallel with precise selection, fork JVMs instead (Surefire
  `forkCount`).
* A test class also depends on the code that computed the static values
  it uses, even when an earlier test class ran that code.  The same
  holds for objects an earlier test class built and this one uses
  (e.g., beans of a cached Spring test context): the test class depends
  on their classes and on what their constructors used.  A value
  computed outside a constructor and then kept in the object (e.g., by
  an init method, or in a factory's arguments) is not followed; calls
  into the classes it came from still are.  Test classes
  that write the same static field (e.g., in `@BeforeEach`) also depend
  on what the earlier ones used, so fewer tests are skipped.  A static
  counter that only adds a constant to itself (e.g., `id = next++`)
  links no test classes.  Storing into a static array, a `java.util`
  collection or atomic links like a static field write when the same
  method reads the static field and stores into it; a store through a
  getter, a helper or a method reference links nothing.  An empty
  `static final` array links nothing, since nothing can be stored in
  it, unless it is read through a class that inherits it.  Setting a
  static field through `java.lang.reflect.Field` links too.  A class
  loaded from a jar (a library, or a sibling module packaged as a jar)
  is never linked this way, and its objects are not followed.
* Test classes have to be loaded by the system class loader, so
  Cocounit sets Surefire `useSystemClassLoader` to `true` (with a
  warning) if it is `false`.  Projects with a `module-info.java` (run
  on the module path by Surefire 3.x) are supported.

#### Method-level selection (experimental)

For JUnit 5+ tests, Cocounit can also select test methods: affected
test classes are still selected as a whole (e.g., by Surefire), and
only their affected test methods are run.  Enable it with
`<methodselection>true</methodselection>` in the plugin configuration
or `-Dcocounit.methodselection=true`.

The dependencies of a test method include those of its class collected
outside of test methods (e.g., `@BeforeAll`), so a change to the test
class itself selects all its methods; the benefit comes from changes
to code used by some test methods only.  Selection falls back to whole
classes when classes run concurrently.  JUnit 3 and 4 tests are always
selected per class.

## Modules

| Module | Description |
| ------ | ----------- |
| `cocounit-core` | Agent, instrumentation, dependency storage, and JUnit integrations (the jar is also the Java agent). |
| `cocounit-maven-plugin` | Maven plugin (`cocounit:select`, ...); its end-to-end scenarios are invoker projects in `src/it`. |

## Developing

A JDK is enough: the Maven Wrapper downloads the pinned Maven 3.9 on
its first run, and the integration tests run their child builds with
it too.

```
JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true" ./mvnw install
```

From Windows `cmd`:

```
set JAVA_TOOL_OPTIONS=-Djdk.attach.allowAttachSelf=true
mvnw.cmd install
```

Add `-Djava.security.manager=allow` to `JAVA_TOOL_OPTIONS` on Java 18
to 23 (it must not be used from Java 24, where the tests that record
file dependencies are skipped).  The build targets Java 8
bytecode; `.github/workflows/build.yml` builds and runs all
integration tests with Java 8, 11, 17, 21, and 25. A push to `main`
whose tree already passed `Build` (an up-to-date pull request) skips
that matrix and concludes `Build` green at once, which still certifies
the commit for `Release`.

Tested combinations: Maven 3.9; JUnit 3.8.2, 4.13.2, 5.3.2, 5.9.3,
5.11.4, and 6.0.3 (Java 17+); Surefire 2.22.2, 3.0.0, and 3.5.2 for
JUnit 5/6.

### Verify

```sh
python3 ci/check.py          # merge gate: steps of ci/gates.json + guards
python3 ci/check.py --guards # guards only
```

Instructions for agents and humans start from `CLAUDE.md`.

### Compare with other tools

`bench/bench.py` compares Cocounit, Ekstazi, STARTS, OpenClover and a
build without test selection on real commits. It needs Python 3.10 or
later, Git, network access and a JDK 8, and is part of no build:

```sh
JAVA_HOME=/path/to/jdk8 python3 bench/bench.py
```

It takes eleven merged changes out of Commons Lang 3.8.1, one at a
time, and keeps their tests: a tool that skips a test class that then
fails missed it. Allow one to two hours on a quiet machine.

`--project` replays another pinned project, with a JDK 21: `digiwf-core`
or `xs2a`, two Spring projects of many modules, whose integration tests
run too. `xs2a-6.10` is an older `xs2a`, replayed with a JDK 8. `--tool`,
which can be repeated, names the tools to compare:

```sh
python3 bench/bench.py ../bench-results --jdk /path/to/jdk21 \
  --project digiwf-core --tool Cocounit --tool STARTS
```

With the four tools, allow four to seven hours and 20 GB of disk space
for `digiwf-core` or `xs2a`. An integration test class that already
fails on your machine without selection, as without Docker, is listed as
not run. On Windows, enable long paths first (`LongPathsEnabled`): paths
in the copies of these projects can pass 260 characters. Turning it on
needs administrator rights; without them, name a short work folder, for
example at a drive root (`C:\bench`). With the setting off, the bench
refuses its default work folder before any build.

To replay the commits of another Maven project, from a reference
commit to the head of a branch:

```sh
python3 bench/bench.py ../bench-results --jdk /path/to/jdk \
  --repository https://example.org/project.git --reference v1.0 --branch main \
  --surefire 2.22.2 --maven-option=-Pprofile
```

`--jdk` defaults to `JAVA_HOME`, `--surefire` to the project's own
version, and `--maven-option` can be repeated. In each round, each commit
takes one build per tool and two without selection; the first round adds
up to one for the execution trace. The replayed project runs its own
build with your rights: replay only projects you would build yourself.
The bench stops when the root `pom.xml` declares a compared tool outside
any profile, or in a profile that Maven activates under the run's
options; a tool in a profile that stays inactive is accepted.

To use a company mirror, add
`--maven-option=--global-settings=/full/path/settings.xml`, which Maven
also reads to find Cocounit and what the bench itself needs.

`--rounds` sets how many times every change is built with every tool. The
default is 3 for Commons Lang and 1 for every other replay. Each round
starts from the state each tool recorded at the reference commit, and the
result gives the median, minimum and maximum times. Each added round
costs about as many builds of the changes as the first. From two rounds
on, a replay of your own commits also keeps a copy of every built folder.

`--cocounit` names the published Cocounit version to measure, in place of
the bench's own. For an unpublished build, `--cocounit-repository` also
names the Maven repository folder that holds it; the bench only reads this
folder. To compare two builds, install each in a folder of its own, since
two builds of one version replace each other (see
[Developing](#developing) for the options the build needs):

```sh
./mvnw install -Dmaven.repo.local=/path/to/before   # then /path/to/after
```

Then run the bench once for each, with the same options and two result
folders:

```sh
python3 bench/bench.py ../results-before --jdk /path/to/jdk21 \
  --project xs2a --tool Cocounit --rounds 3 \
  --cocounit 2.2.0-SNAPSHOT --cocounit-repository /path/to/before
```

"Cocounit build" in the result gives the version and the start of a
SHA-256 of its files, so two builds of one version can be told apart. It
tells files apart, not sources: installing one commit twice can give two
values. Compare the medians, and the gap between minimum and maximum: a
difference smaller than that gap proves little.

After its last timed build, the bench always makes two profiled builds:
the reference commit once more without selection, then with Cocounit,
each a first run from a fresh clone, recorded by Java Flight Recorder.
Neither shows in the timed figures or in `results.csv`. When the tools
chosen leave Cocounit out, only the first is made. `results.md` then
ends with "Where the test time goes": for each side, Cocounit's code, its
database, class loading, garbage collection and waiting for the disk,
with the test JVMs added together and Maven's JVM apart. A measured
figure is a sum of recorded durations, in seconds; an estimated one is a
share of the execution samples, given with their count, and reads "not
conclusive" under 100 samples. The categories overlap: never add them
up. Waits under 1 ms are not seen, and an antivirus only shows as
abnormally long reads and writes. A missing figure reads "not measured"
with its reason. A JDK without Flight Recorder, such as Java 8 before
8u262, makes no profiled build, and the bench says so.

The folder named first is optional. Without it, the bench works in
`bench/target/<project>-<date-time>`, which Git ignores, and prints its
path. A folder you name must be new or empty, outside the checkout or
under `bench/target`, with no space or comma in its path. While the bench runs,
the folder holds the clones, their builds and a Maven repository. When
the run ends, on success, on a failure or on Ctrl+C, the bench deletes
them itself. It keeps `results.md` to read, `results.csv` with one row
per build, the build logs in `logs/`, `probe.log` and
`maven-version.log`. The recordings of the profiled builds stay in
`logs/recordings/`: they hold machine paths, environment variables and
JVM arguments, so check them before sharing them. A file it cannot delete, such as a jar a JVM still
locks, is named in one line at the end of the run. Only Maven itself goes elsewhere: the
wrapper keeps it in `~/.m2/wrapper`.

## Release

The `Release` workflow (`.github/workflows/release.yml`) publishes the
version of `main`, without `-SNAPSHOT`, to Maven Central. It needs a
Central Portal account owning the `pro.cyberyon` namespace, a GPG key
published on a key server, and these repository secrets:

| Secret | Holds |
| ------ | ----- |
| `CENTRAL_USERNAME` | The username of your Portal user token. |
| `CENTRAL_PASSWORD` | The password of your Portal user token. |
| `GPG_PRIVATE_KEY` | The signing key, ASCII-armored (`gpg --armor --export-secret-keys <key id>`). |
| `GPG_PASSPHRASE` | The passphrase of that key. |

On GitHub, open Actions › Release › Run workflow from `main` and choose
the version that follows: after `1.1.1`, `patch` gives `1.1.2-SNAPSHOT`,
`minor` `1.2.0-SNAPSHOT` and `major` `2.0.0-SNAPSHOT`. The run starts
only on a commit whose `Build` workflow passed, so it uploads the
release without running the tests again. It waits up to 90 minutes
until the Portal validates the upload, not until it publishes it, then
pushes tag `v<version>` and the next version on every line marked
`CocounitVersion` to `main`.

When a run fails:

- When `Build` has not passed on the commit, it says so and pushes
  nothing. Wait for `Build` to pass, or fix it, then start again.
- When it cannot read the `Build` runs, it says so and pushes
  nothing. Check the job's `actions: read` permission, then start
  again.
- Before the validation, it pushes nothing and says to check the
  Portal. On central.sonatype.com, drop a failed deployment, fix the
  cause and start again. A deployment the Portal validates after the
  run gave up needs by hand the tag and the next version the run would
  have pushed. Check the Portal the same way after a cancelled run.
- After the validation, it says so, and its `git push` lines show
  which ref reached `origin`. A ref missing there existed only on
  the runner, so you redo it. A missing tag goes on the commit that sets
  the released version, named in the error. A missing `main` (a commit
  pushed to `main` during the run rejects it) gets the next version by
  hand. When both are missing, set the released version on `main`, tag
  it, then set the next version.

Central publishes the validated deployment by itself, so the artefacts
can appear on Central a few minutes after the tag. When Central fails
after validating, publish the deployment again from the Central Portal.

## Credits

Cocounit is a fork of [Ekstazi](https://github.com/gliga/ekstazi),
created by Milos Gligoric, Lamyaa Eloussi, and Darko Marinov, and
distributed under the Apache License 2.0 (see `LICENSE.txt` and
`NOTICE`).

The technique is described in the following
[paper](https://users.ece.utexas.edu/~gligoric/papers/GligoricETAL15Ekstazi.pdf),
which should be cited if Cocounit is used in research:

```bibtex
@inproceedings{GligoricETAL15Ekstazi,
  author = {Gligoric, Milos and Eloussi, Lamyaa and Marinov, Darko},
  title = {Practical Regression Test Selection with Dynamic File Dependencies},
  booktitle = {International Symposium on Software Testing and Analysis},
  pages = {211--222},
  year = {2015},
}
```

## License

Apache License 2.0.  Copyright 2014-present Milos Gligoric;
modifications Copyright 2026-present Cyberyon.
