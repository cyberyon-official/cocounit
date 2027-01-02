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
The hash of a dependency's content (CRC32 or MD5); for class files, computed without debug info by default, so a change to comments or line numbers changes nothing. It also depends on `tracking`: changing it affects every test class. For a class, it also says whether the test class path gives that class: nothing is added when it does, `elsewhere:` starts the checksum when it gives another one or takes it from a jar with other content, `missing:` when it gives none. `rewritten:` starts the checksum of a class file that changed before deferred recording read it: it never matches.
_Avoid_: hash value, fingerprint

**File dependency**:
A file a test class read while it ran, recorded as a dependency only when `tracking` lists its extension.

**Database**:
The record of a module's test classes, their dependencies and the module's constants: the H2 file `cocounit.mv.db`, beside the module's `pom.xml`.
_Avoid_: coverage file, cache

**Constant**:
A `static final` primitive or `String` whose value the compiler copies into the classes that use it. Its name is its class's binary name, a dot, then the field: `p.K$In.NAME`.

**Segment**:
One part of a dependency's path in the database: a folder, a package, a jar, or a root (the module, its project or the local Maven repository), which lets the database move.

**Affected**:
A test class with no dependency in the database, or at least one whose checksum changed, or whose record an earlier build left unsaved. It runs.
_Avoid_: impacted, dirty, changed

**Skipped**:
A test class that is not affected. It does not run.
_Avoid_: excluded, filtered, ignored

**Failing**:
A test class that failed on its last run. It runs again only when it is affected, or when `forcefailing` is set.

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

**Deferred recording**:
The option (`deferredrecording`) that lets the next test class start before the previous one's record is computed and saved: one background thread of the test JVM does both.
_Avoid_: asynchronous recording, background save

**Unsaved record**:
The mark Maven's JVM puts in the database, with deferred recording, on each recorded test class it does not skip. Saving the class's record removes it; left by an earlier build, it makes the class affected.

**Plugin parameter**:
A setting of the Maven plugin, also settable as a Maven property. With the options in `xargs`, which override it, it is the only configuration.

**Reverse replay**:
The bench's mode for its pinned projects: from a pinned commit, one change at a time is replayed while the tests stay. A merged change is taken out of the main code; a prepared change is put in. Every case starts from the state each tool recorded at that commit.

**Prepared change**:
A small patch written for the bench that breaks an existing test class, where no merged change of that kind is usable.
_Avoid_: mutation, synthetic change

**Forward replay**:
The bench's other mode: each first-parent commit of a branch after a reference commit is built in turn, and each tool keeps its state from one commit to the next.

**Build without selection**:
A build with none of the compared tools, where every test class runs: the reference of the bench.
_Avoid_: baseline, full build

**Execution trace**:
The lines each test class goes through, recorded by the bench in a separate build with one JVM per test class and no compared tool.
_Avoid_: coverage

**Profiled build**:
One of the two untimed builds the bench makes after its last timed build: a first run of the reference commit, without selection or with Cocounit, recorded by Flight Recorder to show where the test time goes.
_Avoid_: profile run, profiling build

**Dependent test class**:
In the bench, a test class the execution trace sees in a changed source file, or one that is itself new or changed.

**Needlessly run**:
In the bench, a test class that a tool runs and that is not a dependent test class.

**Certain miss**:
A test class that fails without selection and that the tool did not run.

**Not run**:
In the bench, an integration test class that fails without selection at the pinned commit on this machine, whatever the cause. It counts as neither missed, passed nor failed.
_Avoid_: skipped, excluded

**Suspected miss**:
A test class the tool did not run although it goes through changed lines, or is itself new or changed. A person reads it: test order or a cache can explain it.

**Class-level gap**:
A test class the tool did not run and that goes through a changed class, but not through its changed lines. Information, not a miss.

**Not observable**:
Said of a change the execution trace cannot see, such as added code, a resource or a library version, or of any change when the trace itself failed.

**Selection time**:
The time a tool itself logs for finding the affected test classes. Cocounit's checksum time is not one.

**Periodic full run**:
A build where OpenClover runs every test class on purpose, after a number of optimized builds.

## Relationships

- A module has one **database**, which links each **test class** to its **dependencies**, each with a **checksum**.
- A **test class** is **affected** or **skipped**; a **failing** one can be forced into the **selection**.
- The **agent** records **dependencies** through **instrumentation**; in **safe mode** a test class gets more dependencies, never fewer.
- **Method-level selection** applies only inside an **affected** test class.
