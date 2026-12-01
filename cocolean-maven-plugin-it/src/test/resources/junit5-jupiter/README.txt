Test that Cocolean collects dependencies and selects tests with JUnit 5
(Jupiter on the JUnit Platform): no test is run if nothing changed and
only the affected test class is run after a change (ATest depends on
A, BTest depends on B).  BTest also has a @Nested class, which must be
handled together with its enclosing class.

The same project is used with several Surefire and JUnit versions
(surefireVersion, junitVersion, and javaVersion properties).
