# Tests

- **A test proves a behaviour, not an implementation.** It survives a refactor that changes nothing observable.
- **A test is deterministic.** No sleep, no real clock, no network, no dependency on execution order: clock and randomness are injected. Two exceptions: a core integration test of a race between JVMs on H2's lock file sets the file's clock and holds the lock for a bounded time, since H2 reads both from the file system; a core integration test of a race between a committing session and `Storer`, through the AUTO_SERVER holder, is bounded by a count of saves, since H2 gives no hook into another session's commit.
- **One fake per interface, shared by every test.** Two doubles of the same port diverge.
- **The name says the bug that would slip through if it broke.**
- **Every need of an issue has its test**; a behaviour a Maven user can see also has its end-to-end test (see Layers).
- **The project's own tests use JUnit Jupiter.** One API across the tests; the sample projects under `src/test/resources` and `src/it/samples` keep the JUnit they exercise. Check: guard.
- **Layers:** unit tests in each module's `src/test`; core integration tests in `cocounit-core/src/test`, run by Failsafe after `package` (JUnit run directly with the agent); plugin end-to-end tests (Maven run on sample projects) as invoker projects in `cocounit-maven-plugin/src/it`, one folder per scenario whose `verify.groovy` runs its steps. No network, no database except a local H2 file.
- **A `verify.groovy` ends on the line `true`.** Invoker fails a script that returns anything but true or null, and prints no assertion text; a last `step` or block returns the build output. Check: guard.
