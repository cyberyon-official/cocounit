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

/**
 * JUnit Platform suites (@Suite): the test classes of the suite are
 * selected, not the suite itself (scenario of upstream Ekstazi PR #41).
 */
public class JUnit5SuiteIT extends AbstractJUnit5IT {

    @Test
    public void testSuite() throws Exception {
        String testName = "junit5-suite";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        String[] codeUnderTest = { "ATest.java", "BTest.java", "C1.java" };
        // First run: ATest and BTest through the suite.
        javacJUnit5(testName, 2, "AllTest.java", codeUnderTest);
        javacJUnit5(testName, 0, "AllTest.java", codeUnderTest);
        // C changed: only ATest uses C.
        codeUnderTest = new String[] { "ATest.java", "BTest.java", "C2.java" };
        javacJUnit5(testName, 1, "AllTest.java", codeUnderTest);
        javacJUnit5(testName, 0, "AllTest.java", codeUnderTest);
    }
}
