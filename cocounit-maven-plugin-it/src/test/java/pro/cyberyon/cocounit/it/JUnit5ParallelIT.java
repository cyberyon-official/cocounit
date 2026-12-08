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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import pro.cyberyon.cocounit.it.util.CocounitPaths;

/**
 * JUnit 5 test classes run concurrently (Jupiter parallel execution).
 */
public class JUnit5ParallelIT extends AbstractSurefireIT {

    private static final String TEST_NAME = "junit5-parallel";

    @Test
    public void testAffectedClassIsNeverSkipped() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), TEST_NAME);
        File a = new File(getTestDir(TEST_NAME), "src/main/java/p/A.java");
        String original = new String(Files.readAllBytes(a.toPath()), StandardCharsets.UTF_8);
        try {
            executeCleanTestStep(TEST_NAME, 0, 2);
            executeCleanTestStep(TEST_NAME, 0, 0);
            // A is used only by ATest, but dependencies of concurrently
            // run classes are merged, so BTest may run too.
            Files.write(a.toPath(), original.replace("return 1;", "return 2;").getBytes(StandardCharsets.UTF_8));
            MavenCmd maven = new MavenCmd(getTestDir(TEST_NAME),
                    new MavenCmd.Phase[] { MavenCmd.Phase.CLEAN, MavenCmd.Phase.TEST });
            maven.execute();
            String output = maven.getOutputAsString();
            Assertions.assertEquals(0, maven.getExitStatus(), output);
            Assertions.assertTrue(output.contains("in p.ATest"), output);
            executeCleanTestStep(TEST_NAME, 0, 0);
        } finally {
            Files.write(a.toPath(), original.getBytes(StandardCharsets.UTF_8));
        }
    }
}
