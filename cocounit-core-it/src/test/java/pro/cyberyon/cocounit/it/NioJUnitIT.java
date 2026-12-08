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

import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.it.util.CocounitPaths;

public class NioJUnitIT extends AbstractJUnitIT {

    @Test
    public void testNiofilesread() throws Exception {
        // File dependencies are collected with a SecurityManager, which
        // cannot be installed on Java 24+ (JEP 486).
        Assumptions.assumeTrue(getJavaMajorVersion() < 24);
        String testName = "niofilesread";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);

        int expectedNumOfTests = 1;
        javacJUnit(testName, expectedNumOfTests, "CTest.java", "C1.java", Config.DEPENDENCIES_NIO_N + "=txt");
        Assertions.assertTrue(dependencyExists(testName, "CTest", "README.txt"));
    }

    private static int getJavaMajorVersion() {
        String version = System.getProperty("java.specification.version");
        return Integer.parseInt(version.startsWith("1.") ? version.substring(2) : version);
    }
}
