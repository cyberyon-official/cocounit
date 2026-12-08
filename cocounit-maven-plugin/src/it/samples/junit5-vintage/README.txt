Test that Cocounit works when JUnit 4 tests are run by the JUnit Vintage
engine next to JUnit Jupiter tests: JUnit 4 tests are handled by the
JUnit 4 integration and Jupiter tests by the JUnit Platform
integration.

PublicModernTest is a public Jupiter test class: the Vintage engine
asks JUnit 4 for a runner for it, and gets none.
