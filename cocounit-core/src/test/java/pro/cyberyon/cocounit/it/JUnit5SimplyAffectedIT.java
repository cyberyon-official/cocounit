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

public class JUnit5SimplyAffectedIT extends AbstractJUnit5IT {

    @Test
    public void testSimplyaffected() throws Exception {
        String testName = "junit5-simplyaffected";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        // First run: no dependencies collected yet.
        javacJUnit5(testName, 2, "CTest.java", "C1.java");
        // No change: the test class is not selected.
        javacJUnit5(testName, 0, "CTest.java", "C1.java");
        // C changed: the test class is selected.
        javacJUnit5(testName, 2, "CTest.java", "C2.java");
        javacJUnit5(testName, 0, "CTest.java", "C2.java");
    }
}
