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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Assertions;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Integration tests that compile and run JUnit 5 (Jupiter) tests with
 * the JUnit Platform console launcher and the Cocounit agent (without
 * any build tool, so test selection is done only by Cocounit's
 * JUnit Platform integration).
 */
public abstract class AbstractJUnit5IT extends AbstractIT {

    /** Pattern for the number of successful tests in the summary */
    private static final Pattern TESTS_SUCCESSFUL_LINE = Pattern.compile("\\[\\s*(\\d+) tests successful\\s*\\]");

    @Override
    protected int getNumOfTests(String[] lines) {
        int numOfTests = 0;
        for (String line : lines) {
            Matcher matcher = TESTS_SUCCESSFUL_LINE.matcher(line.trim());
            if (matcher.matches()) {
                numOfTests += Integer.parseInt(matcher.group(1));
            }
        }
        return numOfTests;
    }

    /**
     * Compiles the given test class and code under test (in the test
     * directory), runs the test class, and checks the number of
     * (successfully) run tests.
     */
    protected void javacJUnit5(String testName, int expectedNumOfTests, String testClass, String... codeUnderTest) throws Exception {
        String consoleJar = CocounitPaths.getJUnitPlatformConsoleJarPath();
        Assertions.assertNotNull(consoleJar, "JUnit Platform console launcher not found on the classpath");

        File testdir = getTestDir(testName);
        String[] classpath = new String[] { consoleJar, "." };
        List<String> files = new ArrayList<String>(Arrays.asList(codeUnderTest));
        files.add(testClass);
        JavacCmd javac = new JavacCmd(testdir, classpath, files.toArray(new String[0]));
        javac.execute();
        Assertions.assertTrue(javac.isSuccess(),
                              "Unsuccessful compilation: " +
                              javac.getCommandAsString() + " | " +
                              javac.getOutputAsString());

        JUnit5ConsoleCmd junit = new JUnit5ConsoleCmd(testdir, classpath, testClass.replace(".java", ""), Config.AgentMode.JUNIT, "");
        junit.execute();
        Assertions.assertTrue(junit.isSuccess(),
                              "Unsuccessful JUnit run: " +
                              junit.getCommandAsString() + " | " +
                              junit.getOutputAsString());
        Assertions.assertEquals(expectedNumOfTests, getNumOfTests(junit.getOutput()), junit.getOutputAsString());
    }
}
