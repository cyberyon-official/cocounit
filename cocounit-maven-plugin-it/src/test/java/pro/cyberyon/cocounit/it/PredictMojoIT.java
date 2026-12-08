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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;
import java.util.regex.Matcher;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Check correctness of the prediction goal.
 */
public class PredictMojoIT extends AbstractSurefireIT {

    /** Pattern for the number of tests */
    protected static final Pattern NON_AFFECTED_CLASS = Pattern.compile(".*NonAffected::.*");

    @Test
    public void test() throws Exception {
        String testName = "cocounit-predict";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 1);
        executeCleanTestStep(testName, 0, 1);
    }

    @Test
    public void testXargs() throws Exception {
        String testName = "junit5-jupiter";
        String xargs = "-Dcocounit.xargs=hash.algorithm=MD5";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 5, xargs);
        executePhases(testName, 0, 2, xargs);
    }

    protected void executePhases(String testName, int expectedExitStatus, int expectedNumOfNonAffectedClasses, String... options) throws Exception {
        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.COCOUNITPREDICT };
        MavenCmd maven = new MavenCmd(getTestDir(testName), phases, options);
        maven.execute();
        Assertions.assertEquals(expectedExitStatus, maven.getExitStatus());
        int actualNumOfNonAffectedClasses = getNumOfNonAffectedClasses(maven.getOutput());
        Assertions.assertEquals(expectedNumOfNonAffectedClasses, actualNumOfNonAffectedClasses);
    }

    /**
     * Returns the number of lines that match a pattern.
     */
    protected int getNumOfNonAffectedClasses(String[] lines) {
        int count = 0;
        for (String line : lines) {
            Matcher matcher = NON_AFFECTED_CLASS.matcher(line);
            if (matcher.matches()) {
                count++;
            }
        }
        return count;
    }
}
