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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.Arrays;
import java.util.Properties;

/**
 * The child builds of the ITs run the Maven the wrapper pins.
 */
public class MavenWrapperIT {

    @Test
    public void childBuildRunsThePinnedMavenOfTheWrapper() throws Exception {
        File root = new File(MavenCmd.CMD).getParentFile();
        Properties wrapper = new Properties();
        try (InputStream in = new FileInputStream(new File(root, ".mvn/wrapper/maven-wrapper.properties"))) {
            wrapper.load(in);
        }
        String path = new URL(wrapper.getProperty("distributionUrl")).getPath();
        String[] segments = path.split("/");
        String version = segments[segments.length - 2];

        MavenCmd maven = new MavenCmd(root, new MavenCmd.Phase[0], new String[] { "-v" });
        maven.execute();

        String message = maven.getExceptionMessage() + "\n" + Arrays.toString(maven.getOutput());
        Assertions.assertEquals(0, maven.getExitStatus(), message);
        Assertions.assertTrue(version.startsWith("3.9."), "pinned " + version);
        Assertions.assertTrue(message.contains("Apache Maven " + version), message);
    }
}
