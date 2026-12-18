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

Several JVMs share the file through H2's `AUTO_SERVER` mode: the JVM
that holds the file serves it to the others over TCP. From `select` to
the end of the build, the Maven JVM holds each module's file, so every
test JVM is its client. While a JVM holds the file, every JVM that
opens it connects straight to the address and key H2 writes in
`cocounit.lock.db`; when nothing holds the file, or that connection
fails, it opens the file itself, and `AUTO_SERVER` reaches a live
holder. The Maven JVM releases
the file when the build ends,
failed builds and mvnd included. Without `select`, the first JVM to
open the file serves it. That server listens on the loopback address
only. A write interrupted by a concurrent write,
refused while another JVM takes the file's lock, or cut by the serving
JVM leaving, runs again on a new connection, for 30 s plus one
attempt: the bound is checked after each attempt. H2 refuses a
program that holds the file without `AUTO_SERVER` the same way, so
each test JVM waits that long before its warning.

Each save leaves old chunks behind, which H2 frees only on a full
compaction. The file is compressed. A save compacts a file no build
holds once more than a quarter of it is dead. A `select` build
compacts the file once more than 2% of it is dead, before it holds the
file and when it releases a file a session changed, so a build that
saves ends with a compact file: pages written uncompressed shrink only
then. Either needs no other session to hold the file; a session that
opens meanwhile waits. A JVM killed during a compaction, or a rename of
the compacted file that Windows refuses, leaves
`cocounit.mv.db.tempFile`. The next selection or hold, before any other
open, and the release compact the file again from a read-only open,
because H2 damages a killed file that its first writing session
compacts. Before the selection, Cocounit reads every table and index
once.

The selection opens the file read-only, which leaves it unchanged; while
another JVM holds the file, it reads through that JVM instead. After its
build-start compaction, the hold copies the file to
`cocounit.mv.db.held`. At release, when no row changed, the hold opened
the file alone and no other JVM holds its lock file once the hold closes
it, the copy replaces
the file in one atomic move. A build that saves nothing thus leaves the
file's content and length as it found them; otherwise the copy is
deleted. Accepted loss: a program that opens the file with plain H2 and
its default lock, a pause of more than 25 ms between the release's
lock-file check and its move, or a same-length write within the file
system's time resolution between the copy and the hold's open, loses
that program's saves. Its new test classes run again on the next build,
but a failure or a changed dependency it recorded can be missed, so a
test can be skipped.
A damaged database, or one written by another H2 version, is deleted
with a warning, and every test runs as on a first build. A read-only
database is not damaged: Cocounit warns once that it cannot use it,
loads nothing, runs every test and leaves the file unchanged. The old
`.cocounit/cocounit.db` is never read.

`cocounit:clean` deletes the database, H2's files beside it and the
hold's copy. While a build holds the database, it deletes none of
them and warns: a held file deleted breaks the build that holds it.

H2 reads a `;` in the path as the start of its settings: a module whose
path holds one gets a warning, and all its tests run.

## Consequences

The jar holds no native library, and Java prints no native-access
warning. The H2 Shell of the same H2 version queries the dependencies;
an SQLite client no longer does. A database from Cocounit 1.x is
rebuilt on the first build.
