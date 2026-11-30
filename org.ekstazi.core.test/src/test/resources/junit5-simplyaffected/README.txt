Tests that JUnit 5 (Jupiter) tests run with the JUnit Platform console
launcher are skipped when nothing changed, and are selected after a
change to a class they depend on (C1 and C2 are two versions of C).
