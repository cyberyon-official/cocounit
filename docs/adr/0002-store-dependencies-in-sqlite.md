# 0002 — Store dependencies in SQLite

Status: Superseded by 0003

## Context

One flat file per test class repeats each shared dependency, holds
absolute paths, and answers "which test classes depend on this class?"
only by reading every file. The JDK has no embedded database.

## Decision

Each module has one SQLite database, `.cocounit/cocounit.db`. The
`cocounit-core` jar embeds the SQLite driver in its own class loader, so
projects keep their own driver.

All builds share one copy of the driver's native library, in the local
Maven repository. The home folder is refused: some projects point
`user.home` under `target`, which `clean` deletes.

Cocounit never enables native access, for its driver or for the project:
Java's warning about it, from Java 24, is accepted.

## Consequences

Any SQLite client can query the dependencies, several test JVMs can write
at once, and the database can move with the project. The agent jar is
about 12 MB larger, because it holds the native library of every platform.
