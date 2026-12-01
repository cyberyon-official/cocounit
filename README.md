Ekstazi
=======

Ekstazi is a tool for optimizing software testing. Ekstazi implements
Regression Test Selection (RTS) for Java, which is a technique to
detect a set of tests that can be skipped after a code change.

<img src="ekstazi.jpg" alt="Ekstazi" width="238" height="224"> 

## Developing

If you have Maven, building Ekstazi is trivial:

```
JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true -Djava.security.manager=allow" mvn install
```

(`-Djdk.attach.allowAttachSelf=true` is required from Java 11 and
`-Djava.security.manager=allow` is required on Java 21 to 23; it must
not be used from Java 24, which cannot run a SecurityManager, and the
test of the `dependencies.nio` option is then skipped.)

Building Ekstazi targets Java 8 bytecode specification. The following
Java versions were used successfully to build Ekstazi code.

| Ekstazi SHA | Java | Maven |
| ----------- | ---- | ----- |
| 16fffb9e    | 8; 11; 17; 21 | 3.5.2 |

## Use

The table below shows the known working combination.  (Although we
focus on Java LTS versions, other versions might work as well.)

| Ekstazi SHA | Java | Maven | JUnit |
| ----------- | ---- | ----- | ----- |
| 16fffb9e    | 8; 11 :eight_pointed_black_star: ; 17 :eight_pointed_black_star: ; 21 :eight_pointed_black_star: | 3.5.2 | 3.8.2; 4.10; 4.13.2 |
| 565d9da :large_blue_diamond: | 8; 11 :eight_pointed_black_star: ; 17 :eight_pointed_black_star: ; 21 :eight_pointed_black_star: | 3.9.15 | 3.8.2; 4.13.2; 5.3.2; 5.9.3; 5.11.4; 6.0.3 (Java 17+) |

:large_blue_diamond: With Surefire 2.x and 3.x (JUnit 5/6 tests were
run with Surefire 2.22.2, 3.0.0, and 3.5.2); see
`.github/workflows/build.yml`.

:eight_pointed_black_star: Running these configuration requires
setting an extra option on command line:
```
JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true" mvn ...
```
You need an extra option for Java 21 to 23 if you use the
`dependencies.nio` option (file dependencies are collected with a
SecurityManager, so this option is not available from Java 24):
```
JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true -Djava.security.manager=allow" mvn ...
```

Ekstazi instruments class files up to the newest version supported by
the ASM release it embeds (`asm.version` in `org.ekstazi.core/pom.xml`;
updating ASM is enough to support a new Java version).  Classes that cannot be
instrumented are considered dependencies of all tests run after they
are loaded, so tests are never skipped because of them.

### JUnit 5 (and JUnit 6)

Tests run on the JUnit Platform (JUnit Jupiter 5.x and 6.x) are
supported with the Maven Surefire JUnit Platform provider, i.e.,
Surefire 2.22.0 or newer, including Surefire 3.x (which is now also
supported for JUnit 3 and 4 tests).  No extra configuration is
needed: use the `select` goal as for JUnit 4.

```xml
<plugin>
  <groupId>org.ekstazi</groupId>
  <artifactId>ekstazi-maven-plugin</artifactId>
  <version>${ekstaziVersion}</version>
  <executions>
    <execution>
      <id>ekstazi</id>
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

How it works: the Ekstazi agent jar registers (via `ServiceLoader`)
a `TestExecutionListener`, which collects the dependencies of each
test class, and a `PostDiscoveryFilter`, which removes the test
classes that are not affected by the changes (non-affected classes
are also excluded by Surefire, as for JUnit 4).  Both are inactive
unless the Ekstazi agent is running.

* Selection is done per test class; `@Nested` classes are part of
  their enclosing class.  Dependencies used while a class is prepared
  (e.g., extensions declared with `@ExtendWith`, class-level
  conditions) belong to the class.  See below for the experimental
  method-level selection.
* JUnit 4 tests run by the JUnit Vintage engine are handled by the
  JUnit 4 support of Ekstazi; classes in a `@Suite` are tracked
  individually (not the suite).
* The `PostDiscoveryFilter` matters when Surefire excludes are
  ignored (e.g., with `-Dtest=...`).  JUnit 5.7+ registers it via
  `ServiceLoader`; for older versions, Ekstazi adds it to the
  discovery request when the request is built.
* Dependencies are collected per JVM, so they cannot be attributed
  precisely to test classes that run concurrently.  When Jupiter
  parallel execution is enabled (or a class starts while another is
  running), Ekstazi switches to a safe mode: each test class gets all
  dependencies collected in the JVM until it finishes, so no affected
  test is skipped, but fewer tests are skipped.  To run test classes
  in parallel with precise selection, fork JVMs instead (Surefire
  `forkCount`).
* Test classes have to be loaded by the system class loader, so
  Ekstazi sets Surefire `useSystemClassLoader` to `true` (with a
  warning) if it is `false`.  Projects with a `module-info.java` (run
  on the module path by Surefire 3.x) are supported.

#### Method-level selection (experimental)

For JUnit 5+ tests, Ekstazi can also select test methods: affected
test classes are still selected as a whole (e.g., by Surefire), and
only their affected test methods are run.  Enable it with the
`methodselection` parameter (default: `false`), or on the command
line with `-Dekstazi.methodselection=true`:

```xml
<plugin>
  <groupId>org.ekstazi</groupId>
  <artifactId>ekstazi-maven-plugin</artifactId>
  <version>${ekstaziVersion}</version>
  <configuration>
    <methodselection>true</methodselection>
  </configuration>
  <executions>
    <execution>
      <id>ekstazi</id>
      <goals><goal>select</goal></goals>
    </execution>
  </executions>
</plugin>
```

The dependencies of a test method include those of its class collected
outside of test methods (e.g., `@BeforeAll`), so a change to the test
class itself selects all its methods; the benefit comes from changes
to code used by some test methods only.  Selection falls back to whole
classes when classes run concurrently.  JUnit 3 and 4 tests are always
selected per class.

## Acknowledgments

The Ekstazi Logo was designed by [Vladimir
Petrovic](https://rs.linkedin.com/in/vladimirpetrovicdesign).  We also
thank Aleksandar Milicevic for his feedback on this work and many
members of the open-source community (especially Apache Commons Math
developers, Apache CXF developers, and Apache Caml developers) for
their willingness to communicate with us on topics related to Ekstazi.

## Research

If you have used Ekstazi in a research project, please cite the
following
[paper](https://users.ece.utexas.edu/~gligoric/papers/GligoricETAL15Ekstazi.pdf):

```bibtex
@inproceedings{GligoricETAL15Ekstazi,
  author = {Gligoric, Milos and Eloussi, Lamyaa and Marinov, Darko},
  title = {Practical Regression Test Selection with Dynamic File Dependencies},
  booktitle = {International Symposium on Software Testing and Analysis},
  pages = {211--222},
  year = {2015},
}
```

## Contact

Feel free to get in touch if you have any comments: Milos Gligoric
`<milos.gligoric@gmail.com>`.
