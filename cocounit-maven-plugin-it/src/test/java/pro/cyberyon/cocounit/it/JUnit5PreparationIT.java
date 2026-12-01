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
 * Dependencies used while JUnit 5 prepares a test class (before the
 * class starts) are recorded for the class.
 */
public class JUnit5PreparationIT extends AbstractSurefireIT {

    @Test
    public void testExtensionConstructorDependency() throws Exception {
        String testName = "junit5-extension";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        File settings = new File(getTestDir(testName), "src/main/java/p/Settings.java");
        String original = new String(Files.readAllBytes(settings.toPath()), StandardCharsets.UTF_8);
        try {
            // LimitedTest and OtherTest.
            executeCleanTestStep(testName, 0, 2);
            executeCleanTestStep(testName, 0, 0);
            // Settings is used only by the constructor of Limit.
            Files.write(settings.toPath(), original.replace("return 5;", "return 6;").getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep(testName, 0, 1);
            executeCleanTestStep(testName, 0, 0);
        } finally {
            Files.write(settings.toPath(), original.getBytes(StandardCharsets.UTF_8));
        }
    }
}
