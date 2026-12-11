FirstTest builds a Service, whose constructor reads B, and caches it
in lib.Cache, a class of the module "library". SecondTest runs later
in the same JVM and only calls Service.compute() on the cached object.
UnrelatedTest never touches the cache. Install the library first and
run the tests from "application", so that lib.Cache loads from a jar,
as a test context cache does.

-DtestSources selects the tests: src/test/junit4 (with JUnit 4
coordinates), src/test/junit5, or src/test/concurrent, where the class
named by -Dbuilder builds the Service and the other one waits for it.
