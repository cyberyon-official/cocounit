/*
 * Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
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
 * A static method called through a class that does not declare it.
 */
public class InheritedStaticMethodJUnitIT extends AbstractJUnitIT {

    private static final String TEST_NAME = "inheritedmethod";

    @Test
    public void testHidingMethodAddedToCalledClassSelectsTest() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        String[] codeUnderTest = { "S.java", "B1.java", "C1.java", "CTest.java", "STest.java" };
        javacJUnit(TEST_NAME, 2, "AllTest.java", codeUnderTest);
        javacJUnit(TEST_NAME, 0, "AllTest.java", codeUnderTest);
        // C declares m: only CTest runs.
        codeUnderTest = new String[] { "S.java", "B1.java", "C2.java", "CTest.java", "STest.java" };
        javacJUnit(TEST_NAME, 1, "AllTest.java", codeUnderTest);
        javacJUnit(TEST_NAME, 0, "AllTest.java", codeUnderTest);
    }

    @Test
    public void testHidingMethodAddedToClassBetweenSelectsTest() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        String[] codeUnderTest = { "S.java", "B1.java", "C1.java", "CTest.java", "STest.java" };
        javacJUnit(TEST_NAME, 2, "AllTest.java", codeUnderTest);
        javacJUnit(TEST_NAME, 0, "AllTest.java", codeUnderTest);
        // B, between C and S, declares m: only CTest runs.
        codeUnderTest = new String[] { "S.java", "B2.java", "C1.java", "CTest.java", "STest.java" };
        javacJUnit(TEST_NAME, 1, "AllTest.java", codeUnderTest);
        javacJUnit(TEST_NAME, 0, "AllTest.java", codeUnderTest);
    }
}
