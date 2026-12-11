# cocounit — vocabulary

The name of each domain concept, shared by code, options, logs and the
README. Names come from here; a missing word is added here before it is
used.

## Language

**Regression test selection (RTS)**:
Running, after a change, only the tests whose recorded dependencies changed.
_Avoid_: test impact analysis, incremental testing

**Test class**:
The unit of selection: a JUnit 3, 4, 5 or 6 test class, with its `@Nested` classes.
_Avoid_: test suite, test file

**Dependency**:
A class file or other file a test class used while it ran, recorded with its checksum (`RegData`).
_Avoid_: coverage, impacted file

**Checksum**:
The hash of a dependency's content (CRC32 or MD5); for class files, computed without debug info by default, so a change to comments or line numbers changes nothing. It also depends on `tracking`: changing it affects every test class.
_Avoid_: hash value, fingerprint

**File dependency**:
A file a test class read while it ran, recorded as a dependency only when `tracking` lists its extension.

**Database**:
The record of a module's test classes and their dependencies: the H2 file `cocounit.mv.db`, beside the module's `pom.xml`.
_Avoid_: coverage file, cache

**Segment**:
One part of a dependency's path in the database: a folder, a package, a jar, or a root (the module, its project or the local Maven repository), which lets the database move.

**Affected**:
A test class with no dependency in the database, or at least one whose checksum changed. It runs.
_Avoid_: impacted, dirty, changed

**Skipped**:
A test class that is not affected. It does not run.
_Avoid_: excluded, filtered, ignored

**Failing**:
A test class that failed on its last run. It runs again only when `forcefailing` is set.

**Selection**:
The set of affected (and forced failing) test classes of a run. The **Maven-side selection** computes it before the tests run; the **test-JVM selection** checks each test class again inside the test JVM.

**Incremental compilation**:
The compiler recompiling only the changed sources (maven-compiler-plugin `useIncrementalCompilation=false`: the name is inverted). It has nothing to do with test selection.
_Avoid_: incremental testing

**Selection report**:
`target/cocounit-selection.txt` and the summary log line: each test class of the database whose class file the module's test output still holds (every class when that output is missing or holds no compiled class file, a class file copied from the test resources aside unless a `.java` test source has its path), and its status (`affected`, `failing`, `skipped`).

**Statistics**:
What the goal `cocounit:statistics` prints: the classes that the most test classes depend on, the classes changed by the most commits, and the test classes of a commit's or branch's classes.
_Avoid_: metrics, analytics

**Agent**:
The Cocounit Java agent (the `cocounit-core` jar), attached to the Maven or test JVM, which instruments classes to record dependencies.

**Instrumentation**:
The probes the agent adds to class files so that loading or using a class records it as a dependency of the running test class.

**Safe mode**:
What collection falls back to when test classes run concurrently in one JVM: each test class gets every dependency collected in the JVM until it finishes.

**Method-level selection**:
The experimental option (`methodselection`) that, inside an affected JUnit 5+ test class, runs only its affected test methods.

**Plugin parameter**:
A setting of the Maven plugin, also settable as a Maven property. With the options in `xargs`, which override it, it is the only configuration.

## Relationships

- A module has one **database**, which links each **test class** to its **dependencies**, each with a **checksum**.
- A **test class** is **affected** or **skipped**; a **failing** one can be forced into the **selection**.
- The **agent** records **dependencies** through **instrumentation**; in **safe mode** a test class gets more dependencies, never fewer.
- **Method-level selection** applies only inside an **affected** test class.
