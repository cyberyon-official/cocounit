# Guide: database

Applies to the module database, `cocounit.mv.db` beside the module's
`pom.xml` (`docs/adr/0003-store-dependencies-in-h2.md`).

- **Only `Storer` opens the database.** `FileRecorder` ignores what the driver reads because `Storer` is on the stack, and `CoverageMonitor` ignores H2's own `cocounit.*` files, the hold's copy, and Cocounit's own jar, which H2's threads read. Check: review.
- **The tables are created by `schema.sql`, in the resources of `cocounit-core`.** SQL that defines tables is hard to read inside Java strings; queries stay in `Storer`. Check: review.
- **A database error never fails the build and never skips a test.** `Storer` warns once per build and database, then loads nothing, so the tests run; a read-only file is such a cause, and stays unchanged. Check: review.
- **The driver stays out of the project's classes.** It has its own class loader, and `DriverManager` is never used, so the project gets its own driver. Check: review.
- **Paths start at a symbolic root.** An absolute path makes the database useless once the project moves. Check: review.
- **Unique keys are the only indexes.** Another index makes the database larger and each save slower. Check: review.
