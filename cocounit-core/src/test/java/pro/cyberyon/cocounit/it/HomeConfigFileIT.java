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

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;

public class HomeConfigFileIT extends AbstractJUnitIT {

    private static final String CONTENT = "force.all=true\n";

    @TempDir
    static File sHome;

    private static String sUserHome;

    private static File sConfigFile;

    @BeforeAll
    public static void createHome() throws Exception {
        sUserHome = System.getProperty("user.home");
        sConfigFile = new File(sHome, ".cocounitrc");
        Files.write(sConfigFile.toPath(), CONTENT.getBytes(StandardCharsets.UTF_8));
        System.setProperty("user.home", sHome.getPath());
    }

    @AfterAll
    public static void restoreHome() {
        System.setProperty("user.home", sUserHome);
    }

    @Test
    public void testFileInHomeIsIgnoredAndKept() throws Exception {
        Config.FORCE_ALL_V = false;
        Config.loadConfig("", true);
        Assertions.assertFalse(Config.FORCE_ALL_V);
        Assertions.assertEquals(CONTENT, new String(Files.readAllBytes(sConfigFile.toPath()), StandardCharsets.UTF_8));
    }
}
