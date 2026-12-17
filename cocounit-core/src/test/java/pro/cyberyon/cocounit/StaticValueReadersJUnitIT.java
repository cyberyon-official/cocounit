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
package pro.cyberyon.cocounit;

import org.junit.jupiter.api.Test;

/** An earlier static value links each later test class reading it. */
public class StaticValueReadersJUnitIT extends AbstractJUnitIT {

    @Test
    public void testAStaticValueReadByTwoTestClassesInARowLinksBoth() throws Exception {
        String testName = "static-value-readers";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        String[] codeUnderTest = { "ComputeTest.java", "FirstReaderTest.java", "SecondReaderTest.java", "D1.java" };
        javacJUnit(testName, 3, "AllTest.java", codeUnderTest);
        javacJUnit(testName, 0, "AllTest.java", codeUnderTest);
        // D computed Holder.V: both readers rerun, not only the first.
        codeUnderTest[3] = "D2.java";
        javacJUnit(testName, 3, "AllTest.java", codeUnderTest);
    }
}
