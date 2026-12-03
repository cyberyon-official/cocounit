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

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import pro.cyberyon.cocounit.Config;

public class HomeConfigFileIT extends AbstractJUnitIT {

    private static final String CONTENT = "force.all=true\n";

    @ClassRule
    public static final TemporaryFolder HOME = new TemporaryFolder();

    private static String sUserHome;

    private static File sConfigFile;

    @BeforeClass
    public static void createHome() throws Exception {
        sUserHome = System.getProperty("user.home");
        sConfigFile = HOME.newFile(".cocounitrc");
        Files.write(sConfigFile.toPath(), CONTENT.getBytes(StandardCharsets.UTF_8));
        System.setProperty("user.home", HOME.getRoot().getPath());
    }

    @AfterClass
    public static void restoreHome() {
        System.setProperty("user.home", sUserHome);
    }

    @Test
    public void testFileInHomeIsIgnoredAndKept() throws Exception {
        Config.FORCE_ALL_V = false;
        Config.loadConfig("", true);
        Assert.assertFalse(Config.FORCE_ALL_V);
        Assert.assertEquals(CONTENT, new String(Files.readAllBytes(sConfigFile.toPath()), StandardCharsets.UTF_8));
    }
}
