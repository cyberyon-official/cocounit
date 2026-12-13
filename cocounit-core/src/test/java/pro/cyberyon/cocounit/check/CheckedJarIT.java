/*
 * Copyright 2026-present Cyberyon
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

package pro.cyberyon.cocounit.check;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.data.DependencyAnalyzer;
import pro.cyberyon.cocounit.data.RegData;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.util.FileUtil;

/**
 * A build can replace a jar that the check read.
 */
public class CheckedJarIT {

    @TempDir
    File folder;

    @Test
    public void aCheckedJarCanBeReplacedAndItsChangesAreFound() throws Exception {
        Path jar = folder.toPath().resolve("li b=.jar");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
            addClass(out, "A", RegData.class);
            addClass(out, "B", Storer.class);
            addClass(out, "C", Config.class);
        }
        recordTestsOfClasses(jar, "A", "B", "C");
        Assertions.assertEquals(Arrays.asList("p/ATest.java", "p/BTest.java", "p/CTest.java"),
                AffectedChecker.findNonAffectedClasses(folder, ""));

        Path renamed = folder.toPath().resolve("renamed.jar");
        Files.move(jar, renamed);
        Files.delete(renamed);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(jar))) {
            addClass(out, "A", DependencyAnalyzer.class);
            addClass(out, "C", Config.class);
        }

        Assertions.assertEquals(Collections.singletonList("p/CTest.java"),
                AffectedChecker.findNonAffectedClasses(folder, ""));
        Files.delete(jar);
    }

    private void recordTestsOfClasses(Path jar, String... names) {
        DependencyAnalyzer recorder = new DependencyAnalyzer(Config.createHasher(),
                new Storer(Config.createRootDir(folder)));
        for (String name : names) {
            recorder.saveTestDependencies("p." + name + "Test", "",
                    new String[] { "jar:" + jar.toUri() + "!/p/" + name + ".class" });
        }
        // Closes the jar that saving opened.
        recorder.isTestAffected("p.ATest", "");
    }

    private static void addClass(ZipOutputStream out, String name, Class<?> content) throws IOException {
        out.putNextEntry(new ZipEntry("p/" + name + ".class"));
        out.write(FileUtil.loadBytes(content.getResourceAsStream(content.getSimpleName() + ".class")));
        out.closeEntry();
    }
}
