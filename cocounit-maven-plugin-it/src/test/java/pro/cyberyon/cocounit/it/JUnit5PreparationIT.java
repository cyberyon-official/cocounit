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

import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Dependencies used while JUnit 5 prepares a test class (before the
 * class starts) are recorded for the class.
 * Test classes that it does not use are not.
 */
public class JUnit5PreparationIT extends AbstractSurefireIT {

    private static final String SAMPLE = "junit5-extension";

    private static final String SETTINGS = "src/main/java/p/Settings.java";

    private static final String TESTS = "src/test/java/p/";

    @Test
    public void testExtensionConstructorDependency() throws Exception {
        // Settings is used only by the constructor of Limit.
        checkRerun("LimitedTest,OtherTest", 2, SETTINGS, "return 5;", "return 6;", 1);
    }

    @Test
    public void testAutoDetectedExtensionConstructorDependency() throws Exception {
        checkRerun("LimitedTest", 1, SETTINGS, "return 5;", "return 6;", 1,
                "-Djunit.jupiter.extensions.autodetection.enabled=true");
    }

    @Test
    public void testChangedTestClassDoesNotRerunTheFirstOne() throws Exception {
        checkFieldAdded("LimitedTest,OtherTest", "OtherTest", 1);
        checkFieldAdded("LimitedTest,OtherTest", "OtherTest", 1, "-Dcocounit.methodselection=true");
    }

    @Test
    public void testFirstClassRerunsWithTheTestClassItUses() throws Exception {
        checkFieldAdded("CallingTest,OtherTest", "OtherTest", 2);
        checkFieldAdded("CallingTest,LimitedTest", "LimitedTest", 2);
    }

    @Test
    public void testFirstClassRerunsWithTheTestClassAnAutoDetectedExtensionUses() throws Exception {
        checkFieldAdded("LimitedTest,OtherTest", "OtherTest", 2,
                "-Djunit.jupiter.extensions.autodetection.enabled=true");
    }

    @Test
    public void testFirstClassRerunsWithTheClassItsLocksProviderInspects() throws Exception {
        checkRerun("LockedTest", 1, SETTINGS, "return 5;", "return 6;", 1);
    }

    @Test
    public void testLocksProviderInAJUnitPackageIsNotTakenForJUnit() throws Exception {
        checkRerun("JUnitPackageLockedTest", 1, SETTINGS, "return 5;", "return 6;", 1);
    }

    @Test
    public void testFirstClassRerunsWithTheClassItsLocksProviderInspectsThroughJUnit() throws Exception {
        checkRerun("JUnitHelperLockedTest", 1, SETTINGS, "return 5;", "return 6;", 1);
    }

    // INTERNAL

    private void checkFieldAdded(String tests, String changed, int rerun, String... options) throws Exception {
        String declaration = "class " + changed + " {";
        checkRerun(tests, 2, TESTS + changed + ".java", declaration, declaration + " int added;", rerun, options);
    }

    private void checkRerun(String tests, int all, String path, String before, String after, int rerun,
            String... moreOptions) throws Exception {
        List<String> list = new ArrayList<String>(Arrays.asList("-Dtest=" + tests,
                "-Dsurefire.failIfNoSpecifiedTests=false", "-Dsurefire.runOrder=alphabetical"));
        list.addAll(Arrays.asList(moreOptions));
        String[] options = list.toArray(new String[0]);
        CocounitPaths.removeCocounitDirectories(getClass(), SAMPLE);
        File file = new File(getTestDir(SAMPLE), path);
        String original = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        try {
            executeCleanTestStep(SAMPLE, 0, all, options);
            executeCleanTestStep(SAMPLE, 0, 0, options);
            Files.write(file.toPath(), original.replace(before, after).getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep(SAMPLE, 0, rerun, options);
            executeCleanTestStep(SAMPLE, 0, 0, options);
        } finally {
            Files.write(file.toPath(), original.getBytes(StandardCharsets.UTF_8));
        }
    }
}
