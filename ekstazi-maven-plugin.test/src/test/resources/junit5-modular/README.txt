Same as junit5-jupiter, but the code under test is a named module
(module-info.java), so Surefire 3.x runs the tests on the module path
(test classes are patched into module p).  Requires Java 11+.
