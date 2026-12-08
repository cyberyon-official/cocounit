/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package pro.cyberyon.cocounit.it;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Integration tests for JUnit 5 (JUnit Platform) with Surefire.
 */
public class JUnit5SurefireIT extends AbstractSurefireIT {

    private static final String JUPITER = "junit5-jupiter";
    private static final String FAILING = "junit5-failing";
    private static final String VINTAGE = "junit5-vintage";

    private static final String TRACKING = "-Dcocounit.tracking=json,txt";

    /** Number of tests in junit5-jupiter project */
    private static final int JUPITER_ALL = 5;
    /** Number of tests in ATest (junit5-jupiter project) */
    private static final int JUPITER_ATEST = 3;

    // Surefire 3.x (forkMode parameter was removed in 3.0.0-M8).

    @Test
    public void testJupiterSelectsAffectedClasses() throws Exception {
        checkSelectsAffectedClasses();
    }

    // Classes compiled for the Java version that runs the tests (e.g.,
    // Java 25 class files), which have to be instrumented to collect
    // dependencies.
    @Test
    public void testJupiterSelectsAffectedClassesWithRuntimeBytecode() throws Exception {
        int javaVersion = getJavaMajorVersion();
        checkSelectsAffectedClasses("-DjavaVersion=" + (javaVersion == 8 ? "1.8" : String.valueOf(javaVersion)));
    }

    @Test
    public void testJupiterWithSurefire3_0_0() throws Exception {
        String[] options = { "-DsurefireVersion=3.0.0", "-DjunitVersion=5.9.3" };
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        executeCleanTestStep(JUPITER, 0, JUPITER_ALL, options);
        executeCleanTestStep(JUPITER, 0, 0, options);
    }

    // One JVM per test class (JUNITFORK mode).
    @Test
    public void testJupiterReuseForksFalse() throws Exception {
        String reuseForks = "-DreuseForks=false";
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        executeCleanTestStep(JUPITER, 0, JUPITER_ALL, reuseForks);
        executeCleanTestStep(JUPITER, 0, 0, reuseForks);
    }

    // Surefire ignores excludes when tests are given explicitly, so
    // only the Cocounit post-discovery filter can skip the tests.
    @Test
    public void testJupiterExplicitTests() throws Exception {
        String[] options = { "-Dtest=ATest,BTest", "-Dsurefire.failIfNoSpecifiedTests=false" };
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        executeCleanTestStep(JUPITER, 0, JUPITER_ALL, options);
        executeCleanTestStep(JUPITER, 0, 0, options);
    }

    // Same with JUnit 5.3, which cannot register post-discovery filters
    // with ServiceLoader (added in JUnit 5.7): Cocounit adds its filter
    // when the discovery request is built.
    @Test
    public void testJupiterExplicitTestsWithJUnit5_3() throws Exception {
        String[] options = { "-DsurefireVersion=2.22.2", "-DjunitVersion=5.3.2", "-Dtest=ATest,BTest",
                "-Dsurefire.failIfNoSpecifiedTests=false" };
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        // Surefire 2.22 does not run the @Nested class of BTest when
        // tests are given explicitly (-Dtest=BTest).
        executeCleanTestStep(JUPITER, 0, JUPITER_ALL - 1, options);
        executeCleanTestStep(JUPITER, 0, 0, options);
    }

    // Surefire 2.22 and JUnit 5.3 (post-discovery filters cannot be
    // registered with ServiceLoader before JUnit 5.7).
    @Test
    public void testJupiterWithSurefire2_22() throws Exception {
        String[] options = { "-DsurefireVersion=2.22.2", "-DjunitVersion=5.3.2" };
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        executeCleanTestStep(JUPITER, 0, JUPITER_ALL, options);
        executeCleanTestStep(JUPITER, 0, 0, options);
    }

    // JUnit 6 requires Java 17.
    @Test
    public void testJUnit6() throws Exception {
        Assumptions.assumeTrue(getJavaMajorVersion() >= 17);
        String[] options = { "-DjunitVersion=6.0.3", "-DjavaVersion=17" };
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        executeCleanTestStep(JUPITER, 0, JUPITER_ALL, options);
        executeCleanTestStep(JUPITER, 0, 0, options);
    }

    @Test
    public void testFailingClassesAreRecorded() throws Exception {
        String forcefailing = "-Dcocounit.forcefailing=true";
        CocounitPaths.removeCocounitDirectories(getClass(), FAILING);
        // FailTest (2 tests, 1 failing) and OkTest (2 tests, 1 aborted).
        executeCleanTestStep(FAILING, 1, 4, forcefailing);
        // Only FailTest is forced.
        executeCleanTestStep(FAILING, 1, 2, forcefailing);
        // Nothing is affected.
        executeCleanTestStep(FAILING, 0, 0);
    }

    // JUnit 4 tests run by the Vintage engine next to Jupiter tests.
    @Test
    public void testVintageAndJupiter() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), VINTAGE);
        // LegacyTest (2), ModernTest and PublicModernTest.
        executeCleanTestStep(VINTAGE, 0, 4);
        executeCleanTestStep(VINTAGE, 0, 0);
    }

    // BTest reads README.txt.
    @Test
    public void testTracking() throws Exception {
        Assumptions.assumeTrue(getJavaMajorVersion() < 24);
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        File readme = new File(getTestDir(JUPITER), "README.txt");
        String original = read(readme);
        try {
            executeCleanTestStep(JUPITER, 0, JUPITER_ALL);
            write(readme, original + "1");
            executeCleanTestStep(JUPITER, 0, JUPITER_ALL, TRACKING);
            executeCleanTestStep(JUPITER, 0, 0, TRACKING);
            write(readme, original + "2");
            executeCleanTestStep(JUPITER, 0, JUPITER_ALL - JUPITER_ATEST, TRACKING);
            // Other extensions: all tests run once, then README.txt is ignored.
            executeCleanTestStep(JUPITER, 0, JUPITER_ALL, "-Dcocounit.tracking=json");
            write(readme, original + "3");
            executeCleanTestStep(JUPITER, 0, 0, "-Dcocounit.tracking=json");
        } finally {
            write(readme, original);
        }
    }

    // Java 12 added -Djava.security.manager=disallow.
    @Test
    public void testTrackingRefusedByJava() throws Exception {
        Assumptions.assumeTrue(getJavaMajorVersion() >= 12);
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        MavenCmd maven = new MavenCmd(getTestDir(JUPITER), MavenCmd.Phase.TEST,
                new String[] { TRACKING, "-DargLine=-Djava.security.manager=disallow" });
        maven.execute();
        String output = maven.getOutputAsString();
        Assertions.assertEquals(1, maven.getExitStatus(), output);
        Assertions.assertTrue(output.contains("add -Djava.security.manager=allow"), output);
        Assertions.assertTrue(output.contains("From Java 24, remove tracking"), output);
    }

    // INTERNAL

    private void checkSelectsAffectedClasses(String... options) throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), JUPITER);
        File a = new File(getTestDir(JUPITER), "src/main/java/p/A.java");
        String original = read(a);
        try {
            executeCleanTestStep(JUPITER, 0, JUPITER_ALL, options);
            assertSelection();
            executeCleanTestStep(JUPITER, 0, 0, options);
            assertSelection("skipped p.ATest", "skipped p.BTest");
            // Change A, which is used only by ATest.
            write(a, original.replace("return 1;", "return 2;"));
            executeCleanTestStep(JUPITER, 0, JUPITER_ATEST, options);
            assertSelection("affected p.ATest", "skipped p.BTest");
            executeCleanTestStep(JUPITER, 0, 0, options);
        } finally {
            write(a, original);
        }
        // Reverting the change affects ATest again.
        executeCleanTestStep(JUPITER, 0, JUPITER_ATEST, options);
    }

    /**
     * Checks the selection report (cocounit-selection.txt) of the last
     * run of the junit5-jupiter project.
     */
    private void assertSelection(String... expected) throws Exception {
        File report = new File(getTestDir(JUPITER), "target/cocounit-selection.txt");
        Assertions.assertTrue(report.exists(), "Missing " + report);
        List<String> entries = new ArrayList<String>();
        for (String line : Files.readAllLines(report.toPath(), StandardCharsets.UTF_8)) {
            if (!line.startsWith("#") && !line.trim().isEmpty()) {
                entries.add(line);
            }
        }
        Assertions.assertEquals(Arrays.asList(expected), entries);
    }

    private static int getJavaMajorVersion() {
        String version = System.getProperty("java.specification.version");
        if (version.startsWith("1.")) {
            version = version.substring(2);
        }
        return Integer.parseInt(version);
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File file, String content) throws Exception {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
}
