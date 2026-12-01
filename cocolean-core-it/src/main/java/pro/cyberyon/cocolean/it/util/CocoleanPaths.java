/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocolean, a fork of Ekstazi)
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

package pro.cyberyon.cocolean.it.util;

import java.io.File;

import java.net.URL;

import pro.cyberyon.cocolean.Names;
import pro.cyberyon.cocolean.util.FileUtil;

public class CocoleanPaths {

    public static  String getCocoleanCoreJarPath() {
        return getCocoleanJarPath("cocolean-core-");
    }

    public static String getCocoleanAntJarPath() {
        return getCocoleanJarPath("pro.cyberyon.cocolean.ant-");
    }

    /**
     * Returns path to the JUnit Platform console launcher (standalone
     * jar) if it is on the classpath, null otherwise.
     */
    public static String getJUnitPlatformConsoleJarPath() {
        String classpath = System.getProperty("java.class.path");
        String[] parts = classpath.split(System.getProperty("path.separator"));
        for (String part : parts) {
            if (new File(part).getName().startsWith("junit-platform-console-standalone-") && part.endsWith(".jar")) {
                return part;
            }
        }
        return null;
    }

    public static String getCocoleanJarPath(String prefix) {
        String classpath = System.getProperty("java.class.path");
        String[] parts = classpath.split(System.getProperty("path.separator"));
        for (String part : parts) {
            if (part.contains(prefix + Names.TOOL_VERSION + ".jar")) {
                return part;
            }
        }
        return null;
    }

    public static void removeCocoleanDirectories(Class<?> clz, String dir) throws Exception {
        URL url = clz.getResource("/" + dir + "/README.txt");
        File readme = new File(url.toURI());
        File testdir = readme.getParentFile();
        removeCocoleanDirectory(testdir);
    }

    private static void removeCocoleanDirectory(File dir) {
        if (dir.getName().equals(Names.COCOLEAN_ROOT_DIR_NAME)) {
            FileUtil.deleteDirectory(dir);
        } else {
            for (File child : dir.listFiles()) {
                if (child.isDirectory()) {
                    removeCocoleanDirectory(child);
                }
            }
        }
    }
}
