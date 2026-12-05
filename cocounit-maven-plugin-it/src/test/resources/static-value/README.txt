BTest runs first and computes static values from D.v(). Built with
-DmainSources=src/changed/java, where D.v() returns 0, every test class
that uses one of these values has to be selected, and fails.
UnrelatedTest uses none of them: it stays skipped.

-DtestSources selects the JUnit version of the tests.
