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

/**
 * Every constructor shape runs. A throw links nothing used after it. A
 * constructor storing its argument in a static links the caller.
 */
public class ConstructionJUnitIT extends AbstractJUnitIT {

    @Test
    public void testConstructorShapesRunAndLinkWhatTheirCallerUsed() throws Exception {
        String testName = "construction";
        CocounitPaths.removeCocounitDirectories(getClass(), testName);
        String[] codeUnderTest = { "ATest.java", "BTest.java", "WriterTest.java", "ReaderTest.java", "Shapes.java",
                "D1.java", "V1.java" };
        javacJUnit(testName, 4, "AllTest.java", codeUnderTest);
        javacJUnit(testName, 0, "AllTest.java", codeUnderTest);
        // D changed: only ATest uses it, after Thrower threw.
        codeUnderTest[5] = "D2.java";
        javacJUnit(testName, 1, "AllTest.java", codeUnderTest);
        // V changed: ReaderTest reads what Reg's caller computed.
        codeUnderTest[6] = "V2.java";
        javacJUnit(testName, 2, "AllTest.java", codeUnderTest);
    }
}
