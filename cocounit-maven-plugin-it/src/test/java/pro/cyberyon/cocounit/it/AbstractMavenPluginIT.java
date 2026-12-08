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

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

import pro.cyberyon.cocounit.Names;

/**
 * Integration tests with Maven plugin.
 */
public abstract class AbstractMavenPluginIT extends AbstractIT {

    private String executeStep(String testName, int expectedExitStatus, int expectedNumOfTests, MavenCmd.Phase[] phases, String... options) throws Exception {
        MavenCmd maven = new MavenCmd(getTestDir(testName), phases, options);
        maven.execute();
        Assertions.assertEquals(expectedExitStatus, maven.getExitStatus(), describe(maven));
        int actualNumOfTests = getNumOfTests(maven.getOutput());
        Assertions.assertEquals(expectedNumOfTests, actualNumOfTests, describe(maven));
        return maven.getOutputAsString();
    }

    /**
     * Describes the given (executed) command for assertion messages:
     * the command and the end of its output.
     */
    private static String describe(MavenCmd maven) {
        StringBuilder sb = new StringBuilder();
        sb.append(maven.getCommandAsString().replace('\n', ' ')).append('\n');
        String[] output = maven.getOutput();
        if (output != null) {
            int maxLines = 150;
            for (int i = Math.max(0, output.length - maxLines); i < output.length; i++) {
                sb.append(output[i]).append('\n');
            }
        } else {
            sb.append(maven.getExceptionMessage()).append('\n');
        }
        return sb.toString();
    }

    /** Returns Maven's output. */
    protected String executeCleanTestStep(String testName, int expectedExitStatus, int expectedNumOfTests, String... options) throws Exception {
        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.TEST };
        return executeStep(testName, expectedExitStatus, expectedNumOfTests, phases, options);
    }

    protected void executeCleanVerifyStep(String testName, int expectedExitStatus, int expectedNumOfTests, String... options) throws Exception {
        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.VERIFY };
        executeStep(testName, expectedExitStatus, expectedNumOfTests, phases, options);
    }

    protected void executeCleanStep(String testName, String... options) throws Exception {
        MavenCmd.Phase[] phases = new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN };
        executeStep(testName, 0, 0, phases, options);
    }

    protected static void assertSkipped(File projectDir, String testClass) throws Exception {
        File report = new File(projectDir, "target/cocounit-selection.txt");
        List<String> lines = Files.readAllLines(report.toPath(), StandardCharsets.UTF_8);
        Assertions.assertTrue(lines.contains("skipped " + testClass), report + ": " + lines);
    }
}
