# Guide: toolchain

Read by every `/skillead:milestone` agent (key `toolchain_notes` of
`.claude/loop-issues.json`).

- **Verification commands are the ones in `ci/gates.json`.** An agent never composes its own variant. Check: review.
- **Maven runs through the wrapper.** `./mvnw` (`mvnw.cmd` from Windows `cmd`) at the repo root runs the pinned Maven 3.9; Maven need not be installed. Check: review.
- **The JVM needs agent options.** Integration tests run Maven builds that use Cocounit, so every JVM from Java 11 on needs `JAVA_TOOL_OPTIONS="-Djdk.attach.allowAttachSelf=true"`, plus `-Djava.security.manager=allow` on Java 18 to 23 and never from Java 24 (see README "Developing"). Check: review.
- **A damaged build cache is repaired, never wiped whole.** Remove only the broken artifact's directory under `~/.m2/repository/<groupId path>/<artifactId>/`, or run `./mvnw -U` to re-resolve snapshots. Check: review.
- **Banned commands:** deleting `~/.m2/repository` whole; skipping tests (`-DskipTests`, `-Dmaven.test.skip`) in a gate run; the `deploy` phase or anything that signs or publishes (`maven-gpg-plugin`, `maven-deploy-plugin`); starting the `Release` workflow (`.github/workflows/release.yml`), which only the maintainer does. Check: review.
- **Dependencies:** Maven, no lockfile: every version is pinned in a `pom.xml` (the parent `pom.xml` for shared ones). A new dependency needs a pinned version and a reason in the issue. Check: review.
