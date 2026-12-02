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

import org.junit.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * Mockito's inline mock maker retransforms the mocked classes, which
 * are also instrumented by the Cocounit agent (upstream Ekstazi issue
 * #61).
 */
public class JUnit5MockitoIT extends AbstractSurefireIT {

    private static final String TEST_NAME = "junit5-mockito";

    /** MockTest, StaticMockTest, SpyTest and OtherTest */
    private static final int ALL = 4;

    @Test
    public void testMocksAndSelection() throws Exception {
        checkMocksAndSelection(mockitoVersion());
    }

    // One JVM per test class (JUNITFORK mode).
    @Test
    public void testMocksAndSelectionReuseForksFalse() throws Exception {
        checkMocksAndSelection(mockitoVersion(), "-DreuseForks=false");
    }

    private void checkMocksAndSelection(String... options) throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        File greeter = source("Greeter");
        File clock = source("Clock");
        File counter = source("Counter");
        File other = source("Other");
        String originalGreeter = read(greeter);
        String originalClock = read(clock);
        String originalCounter = read(counter);
        String originalOther = read(other);
        try {
            executeCleanTestStep(TEST_NAME, 0, ALL, options);
            executeCleanTestStep(TEST_NAME, 0, 0, options);
            // Mocked final class: MockTest.
            write(greeter, originalGreeter.replace("\"Hello \"", "\"Hello, \""));
            executeCleanTestStep(TEST_NAME, 0, 1, options);
            // Class with a mocked static method: StaticMockTest.
            write(clock, originalClock.replace("return 12;", "return 6 + 6;"));
            executeCleanTestStep(TEST_NAME, 0, 1, options);
            // Spied class: SpyTest.
            write(counter, originalCounter.replace("return ++count;", "count++;\n        return count;"));
            executeCleanTestStep(TEST_NAME, 0, 1, options);
            // Class that is not mocked: OtherTest.
            write(other, originalOther.replace("return 1;", "return 2 - 1;"));
            executeCleanTestStep(TEST_NAME, 0, 1, options);
            executeCleanTestStep(TEST_NAME, 0, 0, options);
        } finally {
            write(greeter, originalGreeter);
            write(clock, originalClock);
            write(counter, originalCounter);
            write(other, originalOther);
        }
    }

    // Mockito 5 requires Java 11.
    private static String mockitoVersion() {
        return getJavaMajorVersion() == 8 ? "-DmockitoVersion=4.11.0" : "-DmockitoVersion=5.23.0";
    }

    private static int getJavaMajorVersion() {
        String version = System.getProperty("java.specification.version");
        return Integer.parseInt(version.startsWith("1.") ? version.substring(2) : version);
    }

    private File source(String className) throws Exception {
        return new File(getTestDir(TEST_NAME), "src/main/java/p/" + className + ".java");
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File file, String content) throws Exception {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
}
