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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.hash.Hasher;

/**
 * Test classes of a large module share thousands of dependencies: reading
 * them again for each test class makes the selection slow.
 */
public class DependencyHashedOnceIT {

    private static final int NUM_OF_DEPENDENCIES = 2000;

    @TempDir
    Path folder;

    @Test
    public void dependenciesSharedByTestClassesAreReadOnce() throws Exception {
        List<File> dependencies = new ArrayList<File>();
        for (int i = 0; i < NUM_OF_DEPENDENCIES; i++) {
            dependencies.add(Files.createFile(folder.resolve("dependency" + i + ".txt")).toFile());
        }
        Hasher hasher = Config.createHasher();

        List<String> first = hashAll(hasher, dependencies);
        // A dependency that is read again gets another hash.
        for (File dependency : dependencies) {
            Files.write(dependency.toPath(), new byte[] { 1 });
        }

        Assertions.assertEquals(first, hashAll(hasher, dependencies));
    }

    private static List<String> hashAll(Hasher hasher, List<File> files) throws Exception {
        List<String> hashes = new ArrayList<String>();
        for (File file : files) {
            hashes.add(hasher.hashURL(file.toURI().toURL().toExternalForm()));
        }
        return hashes;
    }
}
