# 0006 — Keep configuration per module in the Maven JVM

Status: Accepted

Supersedes 0004

## Context

`Config` holds every option in public static fields that any caller
may rewrite. That shape fits the test JVM: it serves one module, its
agent loads the options once, and the instrumented code reads them on
hot paths with no object at hand.

The Maven JVM runs every module of a build. In a serial build each
module's goals load the options again over the previous module's. With
`-T`, two modules load and read them on two threads at once, so one
module can read the other's database path. Under mvnd the fields also
outlive the build.

## Decision

In the Maven JVM, a goal reads the options of its module into a value
it owns, and hands that value to the code it calls. No goal reads an
option, the database path included, from a static field that another
module's goal can write.

Static state in the Maven JVM is limited to registries of build-wide
resources, keyed by the resource and guarded by a lock, such as the
held database files. It is cleared when the build ends. Which
registries exist is not part of this decision.

The test JVM keeps `Config`'s static fields: it serves one module.

## Consequences

Two modules built on two threads cannot read each other's options, and
a build under mvnd starts from the options of its own modules. A core
class the goals call, such as `AffectedChecker`, takes its options as
a parameter instead of reading `Config`. Code of the Maven side that
still reads `Config`'s static fields is debt this decision retires;
new code never adds such a read.
