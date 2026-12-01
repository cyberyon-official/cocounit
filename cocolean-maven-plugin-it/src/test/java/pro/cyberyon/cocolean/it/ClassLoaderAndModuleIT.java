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

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Assume;
import org.junit.Test;

import pro.cyberyon.cocolean.it.util.CocoleanPaths;

/**
 * Integration tests with Surefire 3.x when tests are not loaded by the
 * system class loader (useSystemClassLoader=false) and when they run
 * on the module path.
 */
public class ClassLoaderAndModuleIT extends AbstractSurefireIT {

    private static final String USE_SYSTEM_CLASS_LOADER_FALSE = "-Dsurefire.useSystemClassLoader=false";

    // Cocolean sets useSystemClassLoader to true (with a warning).
    @Test
    public void testJupiterWithoutSystemClassLoader() throws Exception {
        String testName = "junit5-jupiter";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 5, USE_SYSTEM_CLASS_LOADER_FALSE);
        executeCleanTestStep(testName, 0, 0, USE_SYSTEM_CLASS_LOADER_FALSE);
    }

    @Test
    public void testJUnit4WithoutSystemClassLoader() throws Exception {
        String testName = "lightcocolean";
        String[] options = { "-DsurefireVersion=3.5.2", USE_SYSTEM_CLASS_LOADER_FALSE };
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        executeCleanTestStep(testName, 0, 4, options);
        executeCleanTestStep(testName, 0, 0, options);
    }

    // The code under test is a named module (module-info.java).
    @Test
    public void testJupiterOnModulePath() throws Exception {
        Assume.assumeTrue(getJavaMajorVersion() >= 11);
        String testName = "junit5-modular";
        CocoleanPaths.removeCocoleanDirectories(getClass(), testName);
        File a = new File(getTestDir(testName), "src/main/java/p/A.java");
        String original = new String(Files.readAllBytes(a.toPath()), StandardCharsets.UTF_8);
        try {
            executeCleanTestStep(testName, 0, 5);
            executeCleanTestStep(testName, 0, 0);
            Files.write(a.toPath(), original.replace("return 1;", "return 2;").getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep(testName, 0, 3);
        } finally {
            Files.write(a.toPath(), original.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static int getJavaMajorVersion() {
        String version = System.getProperty("java.specification.version");
        return Integer.parseInt(version.startsWith("1.") ? version.substring(2) : version);
    }
}
