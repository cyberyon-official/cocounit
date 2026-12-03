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
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Integration tests with Maven plugin.
 */
public class MavenPluginIT extends AbstractSurefireIT {

    @Test
    public void testParentPom() throws Exception {
        String testName = "parentpom";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        // Check that nothing is selected.
        executeCleanTestStep(testName, 0, 0, "-o");
    }

    @Test
    public void testForcefailing() throws Exception {
        String testName = "forcefailing";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 1, 2, "-Dcocounit.forcefailing=true");
        // Check that tests are selected again.
        executeCleanTestStep(testName, 1, 2, "-Dcocounit.forcefailing=true", "-o");
    }

    @Test
    public void testForceall() throws Exception {
        String testName = "forceall";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 2, "-Dcocounit.forceall=true");
        // Check that tests are selected again.
        executeCleanTestStep(testName, 0, 2, "-Dcocounit.forceall=true", "-o");
    }

    @Test
    public void testConfigFileIsIgnored() throws Exception {
        String testName = "forceall";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        File configFile = new File(getTestDir(testName), ".cocounitrc");
        try {
            Files.write(configFile.toPath(), "force.all=true\n".getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep(testName, 0, 2);
            executeCleanTestStep(testName, 0, 0, "-o");
        } finally {
            configFile.delete();
        }
    }

    // Only child1, built first, sets hash.algorithm=MD5 (with a trailing comma).
    @Test
    public void testXargs() throws Exception {
        String testName = "childrenpom";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        executeCleanTestStep(testName, 0, 0);
        // The agent also skips tests: only the report proves selection.
        assertSkipped("child1", "p.CTest");
        assertSkipped("child2", "p.ATest");
        // selection.excludes no longer exists and is ignored.
        executeCleanTestStep(testName, 0, 7, "-Dcocounit.xargs=x.enabled=false,selection.excludes=p");
    }

    private void assertSkipped(String module, String testClass) throws Exception {
        File report = new File(getTestDir("childrenpom"), module + "/target/cocounit-selection.txt");
        List<String> lines = Files.readAllLines(report.toPath(), StandardCharsets.UTF_8);
        Assert.assertTrue(report + ": " + lines, lines.contains("skipped " + testClass));
    }

    @Test
    public void testChildrenpom() throws Exception {
        String testName = "childrenpom";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        executeCleanTestStep(testName, 0, 0);
    }

    @Test
    public void testParallelparam() throws Exception {
        String testName = "parallelparam";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4);
        executeCleanTestStep(testName, 0, 0);
        // TODO: Check warning
        // TODO: Check threads
    }

    @Test
    public void testForkmode() throws Exception {
        String testName = "forkmode";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 1, 0);
    }

    @Test
    public void testForkcount() throws Exception {
        String testName = "forkcount";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 1, 0);
    }

    // Tests that Cocounit excludes inner classes too if there is no
    // excludes specified by the user.
    @Test
    public void testExcludesdefault() throws Exception {
        String testName = "excludesdefault";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 2);
    }

    // Tests that Cocounit excludes classes properly when user already
    // excludes some classes in pom.xml.
    @Test
    public void testExcludesuser() throws Exception {
        String testName = "excludesuser";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 2);
    }

    // Tests that Cocounit sets agent mode properly.
    @Test
    public void testReuseforkstrue() throws Exception {
        String testName = "reuseforkstrue";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
    }

    // Tests that Cocounit sets agent mode properly.
    @Test
    public void testReuseforksfalse() throws Exception {
        String testName = "reuseforksfalse";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
    }

    // Tests that Cocounit modifies argLine properly.
    @Test
    public void testArgline() throws Exception {
        String testName = "argline";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
    }

    // Tests that Cocounit instruments Surefire properly even if
    // surefire was run in different module without Cocounit.
    @Test
    public void testOnechildcocounit() throws Exception {
        String testName = "onechildcocounit";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        executeCleanTestStep(testName, 0, 4);
    }

    // Tests Cocounit lifecycle.
    @Test
    public void testCocounitlifecycle() throws Exception {
        String testName = "cocounitlifecycle";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.COCOUNITCOCOUNIT };
        // First run.
        MavenCmd maven = new MavenCmd(getTestDir(testName), phases);
        maven.execute();
        Assert.assertTrue(maven.isSuccess());
        int actualNumOfTests = getNumOfTests(maven.getOutput());
        Assert.assertEquals(4, actualNumOfTests);
        // Second run.
        maven = new MavenCmd(getTestDir(testName), phases);
        maven.execute();
        Assert.assertTrue(maven.isSuccess());
        actualNumOfTests = getNumOfTests(maven.getOutput());
        Assert.assertEquals(0, actualNumOfTests);
    }

    @Test
    public void testJavacbug() throws Exception {
        // TODO: depends on Maven version; check that
        String testName = "javacbug";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);

        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.TESTCOMPILE };
        MavenCmd maven = new MavenCmd(getTestDir(testName), phases);
        maven.execute();
        Assert.assertTrue(maven.isSuccess());
        
        phases = new MavenCmd.Phase[] { MavenCmd.Phase.TEST, MavenCmd.Phase.CLEAN, MavenCmd.Phase.TESTCOMPILE };
        String[] options = new String[] { "-Pcocounit" };
        maven = new MavenCmd(getTestDir(testName), phases, options);
        maven.execute();
        Assert.assertTrue(maven.isSuccess());
    }

    // Tests that parentdir can be changed but also removed when
    // "clean" is invoked.
    @Test
    public void testParentdirtarget() throws Exception {
        String testName = "parentdirtarget";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4);
        // Note that clean will remove .cocounit directory.
        executeCleanTestStep(testName, 0, 4);
    }

    @Test
    public void testParentdirtmp() throws Exception {
        String testName = "parentdirtmp";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4);
        executeCleanTestStep(testName, 0, 0);
    }
}
