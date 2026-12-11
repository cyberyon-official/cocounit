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

package pro.cyberyon.cocounit.data;

import java.io.File;
import java.nio.file.Files;
import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.hash.FileCachingHasher;
import pro.cyberyon.cocounit.hash.Hasher;

/**
 * The debug line of a selection counts only the checksums it computed.
 */
public class ChecksumCostIT {

    @TempDir
    File folder;

    @Test
    public void savingDependenciesCountsNoChecksum() throws Exception {
        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(),
                new Storer(Config.createRootDir(folder)));

        analyzer.saveTestDependencies("p.ATest", "", dependencies("a.txt", "b.txt"));

        assertStartsWith("checksums computed: 0 ", analyzer.describeChecksums());
    }

    @Test
    public void aCheckCountsOnlyTheChecksumsItComputes() throws Exception {
        String[] dependencies = dependencies("a.txt", "b.txt");
        Storer storer = new Storer(Config.createRootDir(folder));
        new DependencyAnalyzer(Config.createHasher(), storer).saveTestDependencies("p.ATest", "", dependencies);
        // Under target/: the hasher's shutdown hook rewrites the file after @TempDir is gone.
        File cacheFile = new File("target/checksum-cost/hasher-cache.txt");
        FileCachingHasher.storeCache(
                Collections.singletonMap(dependencies[0], Config.createHasher().hashURL(dependencies[0])), cacheFile);
        DependencyAnalyzer analyzer = new DependencyAnalyzer(
                new FileCachingHasher(Hasher.Algorithm.CRC32, true, "", cacheFile), storer);

        Assertions.assertFalse(analyzer.isTestAffected("p.ATest", ""));
        Assertions.assertFalse(analyzer.isTestAffected("p.ATest", ""));

        assertStartsWith("checksums computed: 1 ", analyzer.describeChecksums());
    }

    private String[] dependencies(String... names) throws Exception {
        String[] externalForms = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            File file = new File(folder, names[i]);
            Files.write(file.toPath(), new byte[] { (byte) i });
            externalForms[i] = file.toURI().toURL().toExternalForm();
        }
        return externalForms;
    }

    private static void assertStartsWith(String prefix, String actual) {
        Assertions.assertTrue(actual.startsWith(prefix), actual);
    }
}
