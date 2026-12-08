# Tests

- **A test proves a behaviour, not an implementation.** It survives a refactor that changes nothing observable.
- **A test is deterministic.** No sleep, no real clock, no network, no dependency on execution order: clock and randomness are injected.
- **One fake per interface, shared by every test.** Two doubles of the same port diverge.
- **The name says the bug that would slip through if it broke.**
- **Every need of an issue has its test**; a behaviour a Maven user can see also has its end-to-end test (see Layers).
- **The project's own tests use JUnit Jupiter.** One API across the tests; the sample projects under `src/test/resources` and `src/it/samples` keep the JUnit they exercise. Check: guard.
- **Layers:** unit tests in each module's `src/test`; core integration tests in `cocounit-core-it` (JUnit run directly with the agent); plugin end-to-end tests (Maven run on sample projects) as invoker projects in `cocounit-maven-plugin/src/it`, one folder per scenario whose `verify.groovy` runs its steps, and as Java tests in `cocounit-maven-plugin-it`. No network, no database except a local SQLite file.
