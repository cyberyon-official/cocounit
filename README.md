<p align="center">
  <img src="cocounit.jpg" alt="Cocounit — Select. Optimize. Build." width="320">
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

Dependencies are stored in the `.cocounit` directory of each module.

| Parameter (property) | Default | Description |
| -------------------- | ------- | ----------- |
| `skipme` (`cocounit.skipme`) | `false` | Do not use Cocounit (run tests normally). |
| `forceall` (`cocounit.forceall`) | `false` | Run all tests (dependencies are still collected). |
| `forcefailing` (`cocounit.forcefailing`) | `false` | Also run tests that failed last time, even if not affected. |
| `methodselection` (`cocounit.methodselection`) | `false` | Experimental: select JUnit 5+ test methods (see below). |
| `parentdir` (`cocounit.parentdir`) | `${basedir}` | Parent of the `.cocounit` directory. |
| `xargs` (`cocounit.xargs`) | | Additional options for the Cocounit agent. |

When `forceall`, `forcefailing` or `methodselection` is not set, the
corresponding option of the `.cocounitrc` configuration files is used
(`force.all`, `force.failing` and `junit5.method.selection`): the file
in the user home directory, overridden by the file in the module base
directory.  For example, to always rerun failing tests:

```
# ~/.cocounitrc
force.failing=true
```

`mvn cocounit:clean` removes the collected dependencies (all tests run
next time).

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
run and are not listed.  Run Maven with `-X` to also log the list.

### Java

On Java 11+, Cocounit attaches its agent to the Maven JVM, which
requires:

```
JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true" mvn ...
```

The `dependencies.nio` option (file dependencies) installs a
SecurityManager: on Java 18 to 23 add `-Djava.security.manager=allow`;
it is not available from Java 24 (JEP 486).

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
| `cocounit-maven-plugin` | Maven plugin (`cocounit:select`, ...). |
| `cocounit-core-it` | Integration tests of the core (runs JUnit directly with the agent). |
| `cocounit-maven-plugin-it` | Integration tests of the Maven plugin (runs Maven on test projects). |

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
to 23 (it must not be used from Java 24, where the test of the
`dependencies.nio` option is skipped).  The build targets Java 8
bytecode; `.github/workflows/build.yml` builds and runs all
integration tests with Java 8, 11, 17, 21, and 25.

Tested combinations: Maven 3.9; JUnit 3.8.2, 4.13.2, 5.3.2, 5.9.3,
5.11.4, and 6.0.3 (Java 17+); Surefire 2.22.2, 3.0.0, and 3.5.2 for
JUnit 5/6.

### Verify

```sh
python3 ci/check.py          # merge gate: steps of ci/gates.json + guards
python3 ci/check.py --guards # guards only
```

Instructions for agents and humans start from `CLAUDE.md`.

## Release

1. Have a Central Portal account owning the `pro.cyberyon` namespace and a GPG key published on a key server.
2. Add a `<server>` with id `central` and your Portal user token to `~/.m2/settings.xml`.
3. Set the release version on every line marked `CocounitVersion` (`git grep -l CocounitVersion`).
4. Run `./mvnw -P release clean deploy` with the `JAVA_TOOL_OPTIONS` of "Developing".
5. On central.sonatype.com, check the validated deployment holds `cocounit-parent`, `cocounit-core` and `cocounit-maven-plugin`, then press Publish.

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
