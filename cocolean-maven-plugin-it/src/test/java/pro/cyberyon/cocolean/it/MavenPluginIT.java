/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocolean, a fork of Ekstazi)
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

package pro.cyberyon.cocolean.it;

import org.junit.Assert;
import org.junit.Test;

import pro.cyberyon.cocolean.Names;
import pro.cyberyon.cocolean.it.util.CocoleanPaths;

/**
 * Integration tests with Maven plugin.
 */
public class MavenPluginIT extends AbstractSurefireIT {

    @Test
    public void testParentPom() throws Exception {
        String testName = "parentpom";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        // Check that nothing is selected.
        executeCleanTestStep(testName, 0, 0, "-o");
    }

    @Test
    public void testForcefailing() throws Exception {
        String testName = "forcefailing";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 1, 2, "-Dcocolean.forcefailing=true");
        // Check that tests are selected again.
        executeCleanTestStep(testName, 1, 2, "-Dcocolean.forcefailing=true", "-o");
    }

    @Test
    public void testForceall() throws Exception {
        String testName = "forceall";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 2, "-Dcocolean.forceall=true");
        // Check that tests are selected again.
        executeCleanTestStep(testName, 0, 2, "-Dcocolean.forceall=true", "-o");
    }

    @Test
    public void testChildrenpom() throws Exception {
        String testName = "childrenpom";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        executeCleanTestStep(testName, 0, 0);
    }

    @Test
    public void testParallelparam() throws Exception {
        String testName = "parallelparam";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4);
        executeCleanTestStep(testName, 0, 0);
        // TODO: Check warning
        // TODO: Check threads
    }

    @Test
    public void testForkmode() throws Exception {
        String testName = "forkmode";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 1, 0);
    }

    @Test
    public void testForkcount() throws Exception {
        String testName = "forkcount";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 1, 0);
    }

    // Tests that Cocolean excludes inner classes too if there is no
    // excludes specified by the user.
    @Test
    public void testExcludesdefault() throws Exception {
        String testName = "excludesdefault";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 2);
    }

    // Tests that Cocolean excludes classes properly when user already
    // excludes some classes in pom.xml.
    @Test
    public void testExcludesuser() throws Exception {
        String testName = "excludesuser";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 2);
    }

    // Tests that Cocolean sets agent mode properly.
    @Test
    public void testReuseforkstrue() throws Exception {
        String testName = "reuseforkstrue";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
    }

    // Tests that Cocolean sets agent mode properly.
    @Test
    public void testReuseforksfalse() throws Exception {
        String testName = "reuseforksfalse";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
    }

    // Tests that Cocolean modifies argLine properly.
    @Test
    public void testArgline() throws Exception {
        String testName = "argline";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
    }

    // Tests that Cocolean instruments Surefire properly even if
    // surefire was run in different module without Cocolean.
    @Test
    public void testOnechildcocolean() throws Exception {
        String testName = "onechildcocolean";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 7);
        executeCleanTestStep(testName, 0, 4);
    }

    // Tests Cocolean lifecycle.
    @Test
    public void testCocoleanlifecycle() throws Exception {
        String testName = "cocoleanlifecycle";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.COCOLEANCOCOLEAN };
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
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);

        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.TESTCOMPILE };
        MavenCmd maven = new MavenCmd(getTestDir(testName), phases);
        maven.execute();
        Assert.assertTrue(maven.isSuccess());
        
        phases = new MavenCmd.Phase[] { MavenCmd.Phase.TEST, MavenCmd.Phase.CLEAN, MavenCmd.Phase.TESTCOMPILE };
        String[] options = new String[] { "-Pcocolean" };
        maven = new MavenCmd(getTestDir(testName), phases, options);
        maven.execute();
        Assert.assertTrue(maven.isSuccess());
    }

    // Tests that parentdir can be changed but also removed when
    // "clean" is invoked.
    @Test
    public void testParentdirtarget() throws Exception {
        String testName = "parentdirtarget";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4);
        // Note that clean will remove .cocolean directory.
        executeCleanTestStep(testName, 0, 4);
    }

    @Test
    public void testParentdirtmp() throws Exception {
        String testName = "parentdirtmp";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4);
        executeCleanTestStep(testName, 0, 0);
    }
}
