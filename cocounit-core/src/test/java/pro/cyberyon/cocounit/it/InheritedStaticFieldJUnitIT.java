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
 * A static field read through a class that does not declare it
 * (upstream Ekstazi issue #4).
 */
public class InheritedStaticFieldJUnitIT extends AbstractJUnitIT {

    @Test
    public void testInheritedStaticField() throws Exception {
        String testName = "inheritedfield";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        String[] codeUnderTest = { "ATest.java", "BTest.java", "C.java", "I1.java" };
        javacJUnit(testName, 2, "AllTest.java", codeUnderTest);
        javacJUnit(testName, 0, "AllTest.java", codeUnderTest);
        // I changed: both tests read I.field (through C).
        codeUnderTest = new String[] { "ATest.java", "BTest.java", "C.java", "I2.java" };
        javacJUnit(testName, 2, "AllTest.java", codeUnderTest);
        javacJUnit(testName, 0, "AllTest.java", codeUnderTest);
    }
}
