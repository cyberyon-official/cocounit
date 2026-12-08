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

import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Experimental method-level selection for JUnit 5.
 */
public class JUnit5MethodSelectionIT extends AbstractSurefireIT {

    private static final String TEST_NAME = "junit5-methods";

    private static final String METHOD_SELECTION = "-Dcocounit.methodselection=true";

    @Test
    public void testOnlyAffectedMethodsAreRun() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        File a = new File(getTestDir(TEST_NAME), "src/main/java/p/A.java");
        File b = new File(getTestDir(TEST_NAME), "src/main/java/p/B.java");
        String originalA = read(a);
        String originalB = read(b);
        try {
            // usesA, usesB (2 invocations), usesNothing, Inner.usesAToo.
            executeCleanTestStep(TEST_NAME, 0, 5, METHOD_SELECTION);
            executeCleanTestStep(TEST_NAME, 0, 0, METHOD_SELECTION);
            // Only usesA and Inner.usesAToo use A.
            write(a, originalA.replace("return 1;", "return 2;"));
            executeCleanTestStep(TEST_NAME, 0, 2, METHOD_SELECTION);
            executeCleanTestStep(TEST_NAME, 0, 0, METHOD_SELECTION);
            // Only usesB (2 invocations) uses B; it was not run after the
            // change to A, so its saved dependencies must be kept.
            write(b, originalB.replace("return 2;", "return Integer.parseInt(\"2\");"));
            executeCleanTestStep(TEST_NAME, 0, 2, METHOD_SELECTION);
        } finally {
            write(a, originalA);
            write(b, originalB);
        }
    }

    // Without the parameter, test classes are selected as a whole.
    @Test
    public void testClassSelectionByDefault() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        File a = new File(getTestDir(TEST_NAME), "src/main/java/p/A.java");
        String originalA = read(a);
        try {
            executeCleanTestStep(TEST_NAME, 0, 5);
            write(a, originalA.replace("return 1;", "return 2;"));
            executeCleanTestStep(TEST_NAME, 0, 5);
        } finally {
            write(a, originalA);
        }
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File file, String content) throws Exception {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
}
