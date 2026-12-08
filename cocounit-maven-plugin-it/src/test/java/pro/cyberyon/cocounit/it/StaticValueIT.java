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

import java.util.Arrays;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/** Dependencies behind static values that an earlier test class computed. */
public class StaticValueIT extends AbstractSurefireIT {

    private static final String TEST_NAME = "static-value";

    /** Number of JUnit 5 tests */
    private static final int JUPITER_ALL = 11;

    @BeforeEach
    public void removeCocounitDirectories() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
    }

    @Test
    public void testJUnit3() throws Exception {
        String[] options = { "-DtestSources=src/test/junit3", "-DjunitGroupId=junit", "-DjunitArtifactId=junit",
                "-DjunitVersion=3.8.2", "-DsurefireVersion=2.17" };
        executeCleanTestStep(TEST_NAME, 0, 3, options);
        checkOnlyUnrelatedTestIsSkipped(3, options);
    }

    @Test
    public void testJUnit4() throws Exception {
        String[] options = { "-DtestSources=src/test/junit4", "-DjunitGroupId=junit", "-DjunitArtifactId=junit",
                "-DjunitVersion=4.13.2" };
        executeCleanTestStep(TEST_NAME, 0, 3, options);
        checkOnlyUnrelatedTestIsSkipped(3, options);
    }

    @Test
    public void testJUnit5() throws Exception {
        executeCleanTestStep(TEST_NAME, 0, JUPITER_ALL);
        checkOnlyUnrelatedTestIsSkipped(JUPITER_ALL);
    }

    // JUnit 6 requires Java 17.
    @Test
    public void testJUnit6() throws Exception {
        Assumptions.assumeTrue(Float.parseFloat(System.getProperty("java.specification.version")) >= 17);
        String[] options = { "-DjunitVersion=6.0.3", "-DjavaVersion=17" };
        executeCleanTestStep(TEST_NAME, 0, JUPITER_ALL, options);
        checkOnlyUnrelatedTestIsSkipped(JUPITER_ALL, options);
    }

    @Test
    public void testMethodLevelSelection() throws Exception {
        String methodSelection = "-Dcocounit.methodselection=true";
        executeCleanTestStep(TEST_NAME, 0, JUPITER_ALL, methodSelection);
        checkOnlyUnrelatedTestIsSkipped(JUPITER_ALL, methodSelection);
    }

    @Test
    public void testForceallAfterUpgrade() throws Exception {
        executeCleanTestStep(TEST_NAME, 0, JUPITER_ALL, "-DcocounitVersion=1.1.0");
        executeCleanTestStep(TEST_NAME, 0, JUPITER_ALL, "-Dcocounit.forceall=true");
        checkOnlyUnrelatedTestIsSkipped(JUPITER_ALL);
    }

    @Test
    public void testCounterDoesNotLinkTestClasses() throws Exception {
        executeCleanTestStep(TEST_NAME, 0, 2, "-DtestSources=src/test/counter");
        executeCleanTestStep(TEST_NAME, 0, 1, "-DtestSources=src/test/counter-changed");
        assertSkipped(getTestDir(TEST_NAME), "p.LaterTest");
    }

    /** Runs the tests with the changed D.v(). */
    private void checkOnlyUnrelatedTestIsSkipped(int numOfTests, String... options) throws Exception {
        String[] changedOptions = Arrays.copyOf(options, options.length + 1);
        changedOptions[options.length] = "-DmainSources=src/changed/java";
        executeCleanTestStep(TEST_NAME, 1, numOfTests - 1, changedOptions);
        assertSkipped(getTestDir(TEST_NAME), "p.UnrelatedTest");
    }
}
