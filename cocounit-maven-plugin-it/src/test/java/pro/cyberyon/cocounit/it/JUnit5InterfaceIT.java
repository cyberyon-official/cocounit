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

import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/** Superclasses and interfaces of the objects a test uses. */
public class JUnit5InterfaceIT extends AbstractSurefireIT {

    private static final String TEST_NAME = "junit5-interface";

    @Test
    public void testChangeOfInheritedTypeSelectsTest() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        executeCleanTestStep(TEST_NAME, 0, 19);
        executeCleanTestStep(TEST_NAME, 0, 0);
        // UnchangedTest stays skipped.
        executeCleanTestStep(TEST_NAME, 0, 18, "-DmainSources=src/changed/java");
    }
}
