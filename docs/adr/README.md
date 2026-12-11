# Architecture decisions

Read before settling an architecture question. One decision per file,
`NNNN-title.md`, numbered without gaps; a superseded decision keeps its
file, with status "Superseded by NNNN" (guard `adrs_are_indexed`).

| No. | Decision | Status |
|---|---|---|
| [0001](0001-record-architecture-decisions.md) | Record architecture decisions | Accepted |
| [0002](0002-store-dependencies-in-sqlite.md) | Store dependencies in SQLite | Superseded by 0003 |
| [0003](0003-store-dependencies-in-h2.md) | Store dependencies in H2 | Accepted |
| [0004](0004-keep-configuration-per-module-in-maven.md) | Keep configuration per module in the Maven JVM | Accepted |
