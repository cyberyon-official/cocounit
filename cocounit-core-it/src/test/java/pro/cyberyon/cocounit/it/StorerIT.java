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

package pro.cyberyon.cocounit.it;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.data.DependencyAnalyzer;
import pro.cyberyon.cocounit.data.RegData;
import pro.cyberyon.cocounit.data.Storer;

public class StorerIT {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void sharedDependenciesTakeLessSpaceThanFlatFiles() throws Exception {
        File rootDir = Config.createRootDir(folder.getRoot());
        Storer storer = new Storer(rootDir);
        Set<RegData> dependencies = createDependencies(500);

        int flatFilesSize = 0;
        for (int i = 0; i < 50; i++) {
            storer.save("p.Test" + i, "", dependencies);
            for (RegData dependency : dependencies) {
                flatFilesSize += (dependency.getURLExternalForm() + " _ " + dependency.getHash() + "\n").length();
            }
        }

        Assert.assertEquals(500, storer.load("p.Test49", "").size());
        long databaseSize = new File(rootDir, "cocounit.db").length();
        Assert.assertTrue(databaseSize + " >= " + flatFilesSize, databaseSize < flatFilesSize);
    }

    @Test
    public void concurrentSavesKeepEveryDependency() throws Exception {
        final File rootDir = Config.createRootDir(folder.getRoot());
        final Set<RegData> dependencies = createDependencies(10);
        final List<Throwable> failures = new ArrayList<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < 8; i++) {
            final int writer = i;
            Thread thread = new Thread() {
                @Override
                public void run() {
                    try {
                        Storer storer = new Storer(rootDir);
                        for (int j = 0; j < 20; j++) {
                            storer.save("p.Writer" + writer + "Test" + j, "", dependencies);
                        }
                        storer.save("p.CommonTest", "", dependencies);
                    } catch (Throwable t) {
                        synchronized (failures) {
                            failures.add(t);
                        }
                    }
                }
            };
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }

        Assert.assertEquals(new ArrayList<Throwable>(), failures);
        Storer storer = new Storer(rootDir);
        Assert.assertEquals(10, storer.load("p.CommonTest", "").size());
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 20; j++) {
                Assert.assertEquals(10, storer.load("p.Writer" + i + "Test" + j, "").size());
            }
        }
    }

    @Test
    public void aSharedDependencyIsReadOnce() throws Exception {
        File file = folder.newFile("shared.txt");
        Files.write(file.toPath(), new byte[] { 1 });
        String[] externalForms = { file.toURI().toURL().toExternalForm() };
        Storer storer = new Storer(Config.createRootDir(folder.getRoot()));
        DependencyAnalyzer saver = new DependencyAnalyzer(Config.createHasher(), storer);
        saver.saveTestDependencies("p.ATest", "", externalForms);
        saver.saveTestDependencies("p.BTest", "", externalForms);

        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(), storer);
        Assert.assertFalse(analyzer.isTestAffected("p.ATest", ""));
        Files.write(file.toPath(), new byte[] { 2 });

        Assert.assertFalse(analyzer.isTestAffected("p.BTest", ""));
        Assert.assertTrue(new DependencyAnalyzer(Config.createHasher(), storer).isTestAffected("p.BTest", ""));
    }

    @Test
    public void onlyAChangedOutcomeIsWritten() throws Exception {
        File rootDir = Config.createRootDir(folder.getRoot());
        Storer storer = new Storer(rootDir);

        storer.saveOutcome("p.ATest", false);
        Assert.assertFalse(new File(rootDir, "cocounit.db").exists());

        storer.saveOutcome("p.ATest", true);
        Assert.assertEquals(Arrays.asList("p.ATest"), storer.loadFailingClasses());

        storer.saveOutcome("p.ATest", false);
        Assert.assertEquals(new ArrayList<String>(), storer.loadFailingClasses());
    }

    private Set<RegData> createDependencies(int count) throws Exception {
        String directory = folder.getRoot().toURI().toString();
        Set<RegData> dependencies = new HashSet<RegData>();
        for (int i = 0; i < count; i++) {
            dependencies.add(new RegData(directory + "target/classes/p/Dependency" + i + ".class", "123456789" + i));
        }
        return dependencies;
    }
}
