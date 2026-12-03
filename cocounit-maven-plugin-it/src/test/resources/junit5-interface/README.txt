An object a test uses has to record its superclasses and interfaces:
built with -DmainSources=src/changed/java, every test class but
UnchangedTest has to be selected.

AlreadyCreatedTest runs before the tests that read the same static
fields and enum, in the same JVM: no constructor runs for them.
