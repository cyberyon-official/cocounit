# 0003 — Store dependencies in H2

Status: Accepted

## Context

The SQLite driver of 0002 ships a native library per platform, extracts
one per build, and makes Java warn about native access from Java 24.
Several test JVMs of one build write the same database at once.

## Decision

Each module has one H2 database, `cocounit.mv.db`, in `parentdir`: beside
the module's `pom.xml` by default. The `.cocounit` directory keeps the
other files, which only some options write. The `cocounit-core` jar
embeds H2 2.2.224, the last H2 that runs on Java 8, in its own class
loader, so projects keep their own H2.

Several JVMs share the file through H2's `AUTO_SERVER` mode: the first
JVM serves it to the others over TCP. That server listens on the
loopback address only. A write interrupted by a concurrent write,
refused while another JVM takes the file's lock, or cut by the serving
JVM leaving, runs again on a new connection, for 30 s plus one
attempt: the bound is checked after each attempt. H2 refuses a
program that holds the file without `AUTO_SERVER` the same way, so
each test JVM waits that long before its warning.

Each save leaves old chunks behind, which H2 frees only on a full
compaction. The file is compressed. A save compacts the file once more
than a quarter of it is dead, and the build before its tests once more
than 2% of it is: pages written uncompressed shrink only then. Either
needs no other session to hold the file; a session that opens meanwhile
waits. Before the selection, Cocounit reads every table and index once.
A damaged database, or one written by another H2 version, is deleted
with a warning, and every test runs as on a first build. The old
`.cocounit/cocounit.db` is never read.

H2 reads a `;` in the path as the start of its settings: a module whose
path holds one gets a warning, and all its tests run.

## Consequences

The jar holds no native library, and Java prints no native-access
warning. The H2 Shell of the same H2 version queries the dependencies;
an SQLite client no longer does. A database from Cocounit 1.x is
rebuilt on the first build.
