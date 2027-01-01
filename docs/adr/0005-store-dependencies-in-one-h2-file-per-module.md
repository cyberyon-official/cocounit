# 0005 — Store dependencies in one H2 file per module

Status: Accepted

Supersedes 0002, 0003

## Context

Cocounit records, for each test class, the files it depends on, and
reads them back at the next build. Several test JVMs of one build write
that record at once, and the Maven JVM reads it.

A driver with a native library per platform has to extract it on each
build, and makes Java warn about native access on recent versions.
Cocounit runs from Java 8 on.

## Decision

Each module has one H2 database, `cocounit.mv.db`, in `parentdir`:
beside the module's `pom.xml` by default. The `.cocounit` directory
keeps the other files, which only some options write.

The `cocounit-core` jar embeds an H2 version that runs on Java 8, in
its own class loader, so projects keep their own H2.

Several JVMs share the file through H2's `AUTO_SERVER` mode: one JVM
holds the file and serves it to the others, on the loopback address
only.

A database Cocounit cannot use never fails the build and never skips a
test: every test runs, as on a first build. The database of an older
store, `.cocounit/cocounit.db`, is never read.

How the file is held, compacted, repaired and cleaned is not part of
this decision: `docs/agents/database.md` rules it.

## Consequences

The jar holds no native library, and Java prints no native-access
warning. The H2 Shell of the embedded H2 version queries the
dependencies. A database written by another store or another H2
version is rebuilt on the first build.

A change to the way the file is held or compacted changes the database
guide, not this decision. A change of engine, of the one file per
module, or of the sharing between JVMs needs a new decision.
