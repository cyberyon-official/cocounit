# Guide: database

Applies to the module database, `cocounit.mv.db` beside the module's
`pom.xml` (`docs/adr/0005-store-dependencies-in-one-h2-file-per-module.md`).
The decision fixes the engine, the one file per module and the sharing
between JVMs; this guide rules how the file is held, compacted, repaired
and cleaned.

- **Only `Storer` opens the database.** `FileRecorder` ignores what the driver reads because `Storer` is on the stack, and every file the background thread reads because `DeferredRecorder` is, and `CoverageMonitor` ignores H2's own `cocounit.*` files, the hold's copy, and Cocounit's own jar, which H2's threads read. Check: review.
- **The tables are created by `schema.sql`, in the resources of `cocounit-core`.** SQL that defines tables is hard to read inside Java strings; queries stay in `Storer`. Check: review.
- **A database error never fails the build and never skips a test.** `Storer` warns once per build and database, then loads nothing, so the tests run; a read-only file is such a cause, and stays unchanged. The check of the constants is silent on an error. Check: review.
- **The driver stays out of the project's classes.** It has its own class loader, and `DriverManager` is never used, so the project gets its own driver. Check: review.
- **Paths start at a symbolic root.** An absolute path makes the database useless once the project moves. Check: review.
- **Unique keys are the only indexes.** Another index makes the database larger and each save slower. Check: review.
- **No code changes or deletes a row of `Checksum`, `File` or `Segment`.** The test-JVM selection keeps one read of every test class's dependencies, and uses it only for a class whose checksum ids are still the same, so the same ids must mean the same dependencies. Check: review.

## Holding the file

- **The embedded H2 is 2.2.224**, the last H2 that runs on Java 8. Check: review.
- **From `select` to the end of the build, the Maven JVM holds each module's file**, so every test JVM is its client. It releases the file when the build ends, failed builds and mvnd included. Without `select`, the first JVM to open the file serves it. Check: review.
- **A JVM that opens a held file connects straight to its holder**, at the address and key H2 writes in `cocounit.lock.db`. When nothing holds the file, or that connection fails, it opens the file itself, and `AUTO_SERVER` reaches a live holder. Check: review.
- **An interrupted write runs again on a new connection, for 30 s plus one attempt.** Interrupted means: by a concurrent write, refused while another JVM takes the file's lock, or cut by the serving JVM leaving. The bound is checked after each attempt. H2 refuses a program that holds the file without `AUTO_SERVER` the same way, so each test JVM waits that long before its warning. Check: review.
- **The selection opens the file read-only, which leaves it unchanged.** While another JVM holds the file, it reads through that JVM instead. Before the selection, Cocounit reads every table and index once. Check: review.

## Unsaved records

- **With deferred recording, `hold` marks each recorded test class the build does not skip**, with the build's identifier, and never replaces an earlier build's mark: that class's record is still missing. Check: review.
- **Only the transaction that saves the whole record of a test class removes its mark**, or the background thread when the test JVM skips the class. Check: review.
- **Unsaved records are read before the dependencies.** A failed read turns `Storer` off, so nothing loads and the tests run. Check: review.
- **A test thread waits for a save when its class has a record but no mark.** Nothing would tell the next build that this save was lost. Check: review.
- **`schema.sql` runs only when a table is missing.** Even when it creates nothing, H2 blocks the other readers until the commit. Check: review.

## Compaction

- **The file is compressed, and only a full compaction frees what a save leaves behind.** A save compacts a file no build holds once more than a quarter of it is dead. A `select` build compacts the file once more than 2% of it is dead, before it holds the file and when it releases a file a session changed: pages written uncompressed shrink only then. Either needs no other session to hold the file; a session that opens meanwhile waits. Check: review.
- **An unfinished compaction is finished from a read-only open.** A JVM killed during a compaction, or a rename of the compacted file that Windows refuses, leaves `cocounit.mv.db.tempFile`. The next selection or hold, before any other open, and the release compact the file again from a read-only open, because H2 damages a killed file that its first writing session compacts. Check: review.
- **A build that saves nothing leaves the file's content and length as it found them**, except when deferred recording marks unsaved records. After its build-start compaction, the hold copies the file to `cocounit.mv.db.held`. At release, the copy replaces the file in one atomic move when no row changed, the hold opened the file alone, and no other JVM holds its lock file once the hold closes it; otherwise the copy is deleted. Check: review.
- **Accepted loss of that move:** a program that opens the file with plain H2 and its default lock, a pause of more than 25 ms between the release's lock-file check and its move, or a same-length write within the file system's time resolution between the copy and the hold's open, loses that program's saves. Its new test classes run again on the next build, but a failure or a changed dependency it recorded can be missed, so a test can be skipped. Check: review.

## Repair and cleaning

- **A damaged database, or one written by another H2 version, is deleted with a warning**, and every test runs as on a first build. Check: review.
- **A read-only database is not damaged.** Cocounit warns once that it cannot use it, loads nothing, runs every test and leaves the file unchanged. Check: review.
- **Removing the last constant of a module without a recorded test class deletes its database**, unless a program holds it: the summary line would take the empty file for unusable dependencies. Check: review.
- **`cocounit:clean` deletes the database, H2's files beside it and the hold's copy.** While a build holds the database, it deletes none of them and warns: a held file deleted breaks the build that holds it. Check: review.
- **A `;` in the module's path gets a warning, and all its tests run.** H2 reads a `;` in the path as the start of its settings. Check: review.
