# cocounit — product rules

Read when a product case is unclear. One rule per line, in the present
tense, with its reason.

Users: Java developers and CI pipelines building with Maven (Surefire or
Failsafe) and JUnit 3 to 6, who want shorter test runs without losing
the tests that a change can break.

- **Never skip a test that a change may affect.** A wrong skip hides a regression; running too many tests only costs time. When in doubt (a class that cannot be instrumented, concurrent test classes, a missing or unreadable database), Cocounit runs more.
- **Selection is per test class by default.** Method-level selection stays opt-in and experimental, and falls back to whole classes whenever it cannot be precise.
- **Adding the plugin is the only setup.** `mvn test` and `mvn verify` work as before: the first run executes all tests, the next ones the selection. Cocounit adjusts Surefire itself (for example `useSystemClassLoader`) and says so in a warning.
- **Every selection is visible.** Each run logs a summary and writes the selection report, so a user can see why a test did or did not run.
- **The user can always run everything.** `skipme` disables Cocounit, `forceall` runs all tests while still collecting dependencies, and `mvn cocounit:clean` forgets the collected dependencies.
- **Configuration lives in the Maven build.** The plugin parameters, also settable as Maven properties, and `xargs`, which overrides them, are the only configuration, so the selection and the test JVMs use the same options.
- **Cocounit is inactive unless its agent runs.** Its JUnit listener and filter, registered through `ServiceLoader`, do nothing without the agent, so the jar on a classpath changes no other build.
- **Compatibility is part of the product.** The README lists the Java (8 to 25), JUnit and Surefire versions the integration tests cover, because users choose Cocounit for the build they already have.
