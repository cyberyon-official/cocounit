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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.util.FileUtil;
import pro.cyberyon.cocounit.util.Types;

public class StorerIT {

    @TempDir
    File folder;

    private final PrintStream err = System.err;
    private final ByteArrayOutputStream warnings = new ByteArrayOutputStream();

    @BeforeEach
    public void captureWarnings() {
        System.setErr(new PrintStream(warnings, true));
    }

    @AfterEach
    public void printWarnings() {
        System.setErr(err);
        err.print(warnings);
    }

    @Test
    public void sharedDependenciesTakeLessSpaceThanFlatFiles() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer storer = new Storer(rootDir);
        Set<RegData> dependencies = createDependencies(500);

        int flatFilesSize = 0;
        for (int i = 0; i < 50; i++) {
            storer.save("p.Test" + i, "", dependencies);
            for (RegData dependency : dependencies) {
                flatFilesSize += (dependency.getURLExternalForm() + " _ " + dependency.getHash() + "\n").length();
            }
        }

        Assertions.assertEquals(500, storer.load("p.Test49", "").size());
        long databaseSize = new File(folder, "cocounit.mv.db").length();
        Assertions.assertTrue(databaseSize < flatFilesSize, databaseSize + " >= " + flatFilesSize);
    }

    @Test
    public void concurrentSavesKeepEveryDependency() throws Exception {
        final File rootDir = Config.createRootDir(folder);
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

        Assertions.assertEquals(new ArrayList<Throwable>(), failures);
        Storer storer = new Storer(rootDir);
        Assertions.assertEquals(10, storer.load("p.CommonTest", "").size());
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 20; j++) {
                Assertions.assertEquals(10, storer.load("p.Writer" + i + "Test" + j, "").size());
            }
        }
    }

    @Test
    public void aSaveOverH2sArrayBoundKeepsEveryDependency() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        storer.save("p.ATest", "", createDependencies(65537));

        Assertions.assertEquals(65537, storer.load("p.ATest", "").size());
    }

    @Test
    public void aSaveWithMoreSegmentsOnOneLevelThanH2sArrayBoundKeepsEveryDependency() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        String directory = folder.toURI().toString();
        Set<RegData> dependencies = new HashSet<RegData>();
        for (int i = 0; i < 65537; i++) {
            dependencies.add(new RegData(directory + "target/classes/p" + i + "/D.class", "123456789" + i));
        }

        storer.save("p.ATest", "", dependencies);

        Assertions.assertEquals(65537, storer.load("p.ATest", "").size());
        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
    }

    @Test
    public void aSaveHoldingTheSameFileTwiceKeepsItsDependencies() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        String directory = folder.toURI().toString() + "target/classes/p/";
        Set<RegData> dependencies = new HashSet<RegData>();
        dependencies.add(new RegData(directory + "A.class", "1"));
        dependencies.add(new RegData(directory + "A.class", "1"));
        dependencies.add(new RegData(directory + "B.class", "2"));
        dependencies.add(new RegData(directory + "B.class", "3"));

        storer.save("p.ATest", "", dependencies);

        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
        Assertions.assertFalse(storer.isOff());
        Assertions.assertEquals(3, storer.load("p.ATest", "").size());
    }

    @Test
    public void rewrittenSavesKeepTheFileNearItsCompactedSize() throws Exception {
        // Several JVMs stall on H2's lock: size bound only.
        for (int children : new int[] { 1, 3 }) {
            File rootDir = Config.createRootDir(new File(folder, children + "jvms"));
            File database = new File(rootDir.getParentFile(), "cocounit.mv.db");
            for (int round = 0; round < (children == 1 ? 6 : 3); round++) {
                for (String output : saveRound(rootDir, children, round)) {
                    Assertions.assertFalse(children == 1 && output.contains("WARNING: Cocounit"), output);
                }
                if (children > 1) {
                    // Concurrent saves skip compaction (database guide): the build start does it.
                    new Storer(rootDir).loadTestClasses();
                }

                double ratio = sizeOverCompacted(database);
                Assertions.assertTrue(ratio <= 1.5, children + " JVMs, round " + round + ": " + ratio);
            }
        }
        Storer storer = new Storer(Config.createRootDir(new File(folder, "1jvms")));
        for (int i = 0; i < 40; i++) {
            Assertions.assertEquals(100, storer.load("p.Test" + i, "").size(), "p.Test" + i);
        }
    }

    @Test
    public void aHeldFileKeepsEverySaveAndEndsCompactAfterEachRelease() throws Exception {
        File heldDir = new File(folder, "held");
        File rootDir = Config.createRootDir(heldDir);
        File database = new File(heldDir, "cocounit.mv.db");
        File lock = new File(heldDir, "cocounit.lock.db");
        for (int round = 0; round < 3; round++) {
            try {
                new Storer(rootDir).hold();
                Assertions.assertTrue(lock.exists(), "nothing holds the file");
                // Three JVMs without a holder warned in 1 run of 3 only.
                for (String output : saveRound(rootDir, 8, round)) {
                    Assertions.assertFalse(output.contains("WARNING: Cocounit"), output);
                }
            } finally {
                Storer.release();
            }

            Assertions.assertFalse(lock.exists());
            double ratio = sizeOverCompacted(database);
            Assertions.assertTrue(ratio <= 1.5, "round " + round + ": " + ratio);
        }
        // The released file opens again, every row kept.
        Storer storer = new Storer(rootDir);
        for (int i = 0; i < 40; i++) {
            Assertions.assertEquals(100, storer.load("p.Test" + i, "").size(), "p.Test" + i);
        }
    }

    @Test
    public void aReleaseCompactsASaveH2HasNotWrittenYet() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        storer.save("p.ATest", "", createDependencies(1000));
        try {
            storer.hold();
            try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE");
                    Statement statement = server.createStatement()) {
                // Puts H2's background write off past the test.
                statement.execute("SET WRITE_DELAY 3600000");
            }
            storer.save("p.ATest", "", createDependencies(999));
        } finally {
            Storer.release();
        }

        Assertions.assertEquals(999, storer.load("p.ATest", "").size());
        File released = new File(folder, "released.mv.db");
        Files.move(new File(folder, "cocounit.mv.db").toPath(), released.toPath());
        double ratio = sizeOverCompacted(released);
        Assertions.assertTrue(ratio <= 1.5, String.valueOf(ratio));
    }

    @Test
    public void onlyALiveHolderHoldsTheFileNotAStrayLockFile() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        storer.save("p.SavedTest", "", createDependencies(1));
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE")) {
            Assertions.assertTrue(storer.isHeld());
        }
        // A killed build leaves its lock file behind.
        Assertions.assertTrue(new File(folder, "cocounit.lock.db").createNewFile());
        Assertions.assertFalse(storer.isHeld());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "only Windows keeps a file deleted while open, refusing every"
            + " open; POSIX unlinks it at once, a missing lock file every other test already covers")
    public void aLockFileBeingDeletedTurnsNothingOff() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        File lock = new File(folder, "cocounit.lock.db");
        Assertions.assertTrue(lock.createNewFile());
        try (FileChannel deleting = FileChannel.open(lock.toPath(), StandardOpenOption.READ,
                StandardOpenOption.DELETE_ON_CLOSE);
                FileChannel reading = FileChannel.open(lock.toPath(), StandardOpenOption.READ)) {
            deleting.close();
            storer.turnOffIfUnusable();
        }
        storer.save("p.SavedTest", "", createDependencies(1));

        Assertions.assertEquals(1, storer.load("p.SavedTest", "").size());
        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
    }

    @Test
    public void commitsOfAnotherSessionDuringTheCompactionCheckTurnNothingOff() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        AtomicBoolean isSaving = new AtomicBoolean(true);
        List<SQLException> failures = new ArrayList<SQLException>();
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE");
                Statement statement = server.createStatement()) {
            statement.execute("CREATE TABLE Scratch(v INT)");
            statement.execute("INSERT INTO Scratch VALUES (0)");
            Thread committer = new Thread(() -> {
                try {
                    while (isSaving.get()) {
                        statement.executeUpdate("UPDATE Scratch SET v = v + 1");
                    }
                } catch (SQLException ex) {
                    failures.add(ex);
                }
            });
            committer.start();
            try {
                for (int i = 0; i < 300; i++) {
                    storer.save("p.SavedTest", "", createDependencies(1));
                }
            } finally {
                isSaving.set(false);
                committer.join();
            }
        }

        Assertions.assertEquals(new ArrayList<SQLException>(), failures);
        Assertions.assertEquals(1, storer.load("p.SavedTest", "").size());
        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
    }

    @Test
    public void aReadOfAFileAnotherJvmServesSeesItsSaves() throws Exception {
        File rootDir = Config.createRootDir(folder);
        List<String> testClasses;
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE");
                Statement statement = server.createStatement()) {
            createTables(statement);
            statement.execute("INSERT INTO Test(className, methodName) VALUES ('p.ServedTest', '')");
            testClasses = new Storer(rootDir).loadTestClasses();
        }

        Assertions.assertEquals(Arrays.asList("p.ServedTest"), testClasses);
        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
    }

    @Test
    public void aReleaseNeverReplacesAFileAnotherJvmServes() throws Exception {
        File rootDir = Config.createRootDir(folder);
        new Storer(rootDir).save("p.SavedTest", "", createDependencies(1));
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE");
                Statement statement = server.createStatement()) {
            statement.execute("INSERT INTO Test(className, methodName) VALUES ('p.EarlyTest', '')");
            statement.execute("CHECKPOINT");
            try {
                new Storer(rootDir).hold();
            } finally {
                Storer.release();
            }
            statement.execute("INSERT INTO Test(className, methodName) VALUES ('p.LateTest', '')");
        }

        Assertions.assertEquals(Arrays.asList("p.EarlyTest", "p.LateTest", "p.SavedTest"),
                new Storer(rootDir).loadTestClasses());
        Assertions.assertFalse(new File(folder, "cocounit.mv.db.held").exists());
    }

    /** Runs a round of test JVMs that split 40 classes; returns their outputs. */
    private List<String> saveRound(File rootDir, int children, int round) throws Exception {
        List<Process> processes = new ArrayList<Process>();
        for (int child = 0; child < children; child++) {
            processes.add(new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                    System.getProperty("java.class.path"), StorerIT.class.getName(), rootDir.getPath(),
                    String.valueOf(round), String.valueOf(child * 40 / children),
                    String.valueOf((child + 1) * 40 / children))
                    .redirectErrorStream(true).redirectOutput(new File(folder, "child" + child + ".txt"))
                    .start());
        }
        List<String> outputs = new ArrayList<String>();
        try {
            for (int child = 0; child < children; child++) {
                Process process = processes.get(child);
                Assertions.assertTrue(process.waitFor(5, TimeUnit.MINUTES),
                        "child " + child + " of round " + round + " never exited");
                String output = new String(Files.readAllBytes(new File(folder, "child" + child + ".txt").toPath()),
                        StandardCharsets.UTF_8);
                Assertions.assertEquals(0, process.exitValue(), output);
                outputs.add(output);
            }
        } finally {
            for (Process process : processes) {
                process.destroyForcibly().waitFor();
            }
        }
        return outputs;
    }

    @Test
    public void theNextBuildCompactsAFileWrittenUncompressed() throws Exception {
        // Close-time compaction packs the chunks in place, still uncompressed.
        try (Connection older = openAsAnotherJvm(";MAX_COMPACT_TIME=60000;NON_KEYWORDS=VALUE");
                Statement statement = older.createStatement()) {
            createTables(statement);
            // Packed by the close up to about 2000 rows only.
            statement.execute("INSERT INTO Test(className, methodName) SELECT 'p.' || REPEAT('Name', 20)"
                    + " || RAWTOHEX(HASH('SHA-256', CAST(X AS VARCHAR))), '' FROM SYSTEM_RANGE(1, 2000)");
        }
        int fillRate = 100;
        try (Connection older = openAsAnotherJvm(";MAX_COMPACT_TIME=0;NON_KEYWORDS=VALUE");
                Statement statement = older.createStatement()) {
            // One row at a time, until the build start's bound.
            for (int id = 1; fillRate >= 98 && id <= 2000; id++) {
                statement.execute("UPDATE Test SET failing = 1 WHERE id = " + id);
                statement.execute("CHECKPOINT");
                try (ResultSet result = statement.executeQuery("SELECT SETTING_VALUE"
                        + " FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME = 'info.CHUNKS_FILL_RATE'")) {
                    Assertions.assertTrue(result.next());
                    fillRate = result.getInt(1);
                }
            }
        }
        File rootDir = Config.createRootDir(new File(folder, "module"));
        File database = new File(rootDir.getParentFile(), "cocounit.mv.db");
        Files.createDirectories(database.toPath().getParent());
        Files.move(new File(folder, "cocounit.mv.db").toPath(), database.toPath());
        // The case a save's bound of 75 leaves grown.
        Assertions.assertTrue(fillRate >= 75 && fillRate < 98, "fill rate " + fillRate);
        Assertions.assertTrue(sizeOverCompacted(database) > 1.5, "the older file is already compact");

        Assertions.assertEquals(2000, new Storer(rootDir).loadTestClasses().size());

        double ratio = sizeOverCompacted(database);
        Assertions.assertTrue(ratio <= 1.5, String.valueOf(ratio));
    }

    @Test
    public void aNoChangeBuildLeavesACompactedFileAlone() throws Exception {
        File rootDir = Config.createRootDir(folder);
        // Compacted to 2.5 MB, it reads fill rate 99.
        main(new String[] { rootDir.getPath(), "0", "0", "400" });
        Assertions.assertTrue(buildStartCompacts(rootDir), "the saved file was not compacted");

        Assertions.assertFalse(buildStartCompacts(rootDir), "a no-change build compacted");

        Assertions.assertEquals(100, new Storer(rootDir).load("p.Test399", "").size());
    }

    /** Whether a build start writes H2's compaction file. */
    private static boolean buildStartCompacts(File rootDir) throws Exception {
        File tempFile = new File(rootDir.getParentFile(), "cocounit.mv.db.tempFile");
        AtomicBoolean seen = new AtomicBoolean();
        Thread watcher = new Thread(() -> {
            while (!seen.get() && !Thread.currentThread().isInterrupted()) {
                seen.set(tempFile.exists());
            }
        });
        watcher.start();
        try {
            new Storer(rootDir).loadTestClasses();
        } finally {
            watcher.interrupt();
            watcher.join();
        }
        return seen.get();
    }

    /** A round's test JVM: rootDir, round, first and end class. */
    public static void main(String[] args) {
        Storer storer = new Storer(new File(args[0]));
        int round = Integer.parseInt(args[1]);
        for (int i = Integer.parseInt(args[2]); i < Integer.parseInt(args[3]); i++) {
            Set<RegData> dependencies = new HashSet<RegData>();
            for (int j = 0; j < 100; j++) {
                String checksum = j % 10 == 0 ? "round" + round : "1";
                dependencies.add(new RegData("file:/p/Dependency" + i + "_" + j + ".class", checksum));
            }
            storer.save("p.Test" + i, "", dependencies);
        }
    }

    @Test
    public void aSharedDependencyIsReadOnce() throws Exception {
        File file = new File(folder, "shared.txt");
        Files.write(file.toPath(), new byte[] { 1 });
        String[] externalForms = { file.toURI().toURL().toExternalForm() };
        Storer storer = new Storer(Config.createRootDir(folder));
        DependencyAnalyzer saver = new DependencyAnalyzer(Config.createHasher(), storer);
        saver.saveTestDependencies("p.ATest", "", externalForms);
        saver.saveTestDependencies("p.BTest", "", externalForms);

        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(), storer);
        Assertions.assertFalse(analyzer.isTestAffected("p.ATest", ""));
        Files.write(file.toPath(), new byte[] { 2 });

        Assertions.assertFalse(analyzer.isTestAffected("p.BTest", ""));
        Assertions.assertTrue(new DependencyAnalyzer(Config.createHasher(), storer).isTestAffected("p.BTest", ""));
    }

    @Test
    public void aPathSharedByTestClassesIsReadOnce() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        for (int i = 0; i < 20; i++) {
            storer.save("p.Test" + i, "", createDependencies(10));
        }

        Map<String, Set<RegData>> loaded;
        int readPaths = 0;
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE");
                Statement statement = server.createStatement()) {
            statement.execute("SET QUERY_STATISTICS TRUE");
            loaded = storer.loadClassDependencies();
            String sql;
            try (ResultSet result = statement.executeQuery("SELECT SQL_STATEMENT FROM"
                    + " INFORMATION_SCHEMA.QUERY_STATISTICS WHERE SQL_STATEMENT LIKE '%JOIN File %'")) {
                Assertions.assertTrue(result.next(), "H2 recorded no query of the load");
                sql = result.getString(1);
            }
            try (ResultSet result = statement.executeQuery(sql)) {
                while (result.next()) {
                    for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
                        String value = result.getString(i);
                        if (value != null && value.endsWith(".class")) {
                            readPaths++;
                        }
                    }
                }
            }
        }

        Assertions.assertEquals(10, readPaths);
        Assertions.assertEquals(20, loaded.size());
        for (Set<RegData> dependencies : loaded.values()) {
            Assertions.assertEquals(toTexts(createDependencies(10)), toTexts(dependencies));
        }
    }

    @Test
    public void everyLoadReturnsWhatWasSaved() throws Exception {
        String classes = folder.toURI() + "target/classes/p/";
        RegData shared = new RegData(classes + "Shared.class", "1");
        RegData before = new RegData(classes + "Changed.class", "2");
        RegData after = new RegData(classes + "Changed.class", "3");
        RegData data = new RegData(folder.toURI() + "data.txt", "4");
        RegData ofMethod = new RegData(classes + "OfMethod.class", "5");
        Storer storer = new Storer(Config.createRootDir(folder));
        storer.save("p.ATest", "", new HashSet<RegData>(Arrays.asList(shared, before, data)));
        storer.save("p.BTest", "", new HashSet<RegData>(Arrays.asList(shared, after)));
        storer.save("p.ATest", "aMethod", Collections.singleton(ofMethod));

        Map<String, Set<RegData>> loaded = storer.loadClassDependencies();

        Set<String> bothTests = new HashSet<String>(Arrays.asList("p.ATest", "p.BTest"));
        Set<String> textsOfATest = toTexts(Arrays.asList(shared, before, data));
        Assertions.assertEquals(bothTests, loaded.keySet());
        Assertions.assertEquals(textsOfATest, toTexts(loaded.get("p.ATest")));
        Assertions.assertEquals(toTexts(Arrays.asList(shared, after)), toTexts(loaded.get("p.BTest")));

        Map<String, Set<String>> testClasses = new HashMap<String, Set<String>>();
        testClasses.put("module:/target/classes/p/Shared.class", bothTests);
        testClasses.put("module:/target/classes/p/Changed.class", bothTests);
        testClasses.put("module:/data.txt", Collections.singleton("p.ATest"));
        Assertions.assertEquals(testClasses, storer.loadTestClassesByDependency());

        Set<String> textsOfMethod = toTexts(Collections.singleton(ofMethod));
        Assertions.assertEquals(textsOfATest, toTexts(storer.load("p.ATest", "")));
        Assertions.assertEquals(textsOfMethod, toTexts(storer.load("p.ATest", "aMethod")));
        Assertions.assertEquals(textsOfMethod, toTexts(storer.loadMethodDependencies("p.ATest")));
    }

    @Test
    public void aSaveDuringALoadHidesNoDependency() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer saver = new Storer(rootDir);
        Storer loader = new Storer(rootDir);
        Set<RegData> first = createDependencies(10);
        Set<RegData> second = createDependencies(9);
        second.add(new RegData(folder.toURI() + "target/classes/p/Dependency9.class", "1"));
        saver.save("p.ATest", "", first);
        AtomicBoolean isSaving = new AtomicBoolean(true);
        Set<Integer> loadedSizes = new HashSet<Integer>();
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE")) {
            Thread loading = new Thread(() -> {
                while (isSaving.get()) {
                    Set<RegData> loaded = loader.loadClassDependencies().get("p.ATest");
                    loadedSizes.add(loaded == null ? 0 : loaded.size());
                }
            });
            loading.start();
            try {
                for (int i = 0; i < 300; i++) {
                    saver.save("p.ATest", "", i % 2 == 0 ? second : first);
                }
            } finally {
                isSaving.set(false);
                loading.join();
            }
        }

        // Empty when no load ran.
        Assertions.assertEquals(Collections.singleton(10), loadedSizes);
        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
    }

    @Test
    public void aDependencyWithoutItsChecksumRunsEveryTestClass() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        storer.save("p.ATest", "", createDependencies(2));
        try (Connection connection = openAsAnotherJvm(";NON_KEYWORDS=VALUE");
                Statement statement = connection.createStatement()) {
            Assertions.assertEquals(1, statement.executeUpdate("DELETE FROM Checksum WHERE value = '1234567890'"));
        }

        Assertions.assertTrue(storer.loadClassDependencies().isEmpty());
        Assertions.assertTrue(storer.isOff());
        Assertions.assertEquals(2, warnings.toString().split("WARNING: Cocounit", -1).length, warnings.toString());
    }

    @Test
    public void theDependencyReadsDoNotGrowWithTheCheckedClasses() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer saver = new Storer(rootDir);
        RegData shared = createUpToDateDependency(folder, "shared");
        List<String> testClasses = new ArrayList<String>();
        for (int i = 0; i < 30; i++) {
            testClasses.add("p.Test" + i);
            saver.save("p.Test" + i, "",
                    new HashSet<RegData>(Arrays.asList(shared, createUpToDateDependency(folder, "file" + i))));
        }

        DependencyReads ownRead;
        DependencyReads oneClass;
        DependencyReads threeClasses;
        DependencyReads thirtyClasses;
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE");
                Statement statement = server.createStatement()) {
            ownRead = readDependencies(statement, () -> new Storer(rootDir).load("p.Test0", ""));
            oneClass = readDependencies(statement,
                    () -> assertNoneAffected(rootDir, Collections.nCopies(3, "p.Test0")));
            threeClasses = readDependencies(statement, () -> assertNoneAffected(rootDir, testClasses.subList(0, 3)));
            thirtyClasses = readDependencies(statement, () -> assertNoneAffected(rootDir, testClasses));
        }

        Assertions.assertTrue(oneClass.numOfPathReads > 0, "H2 recorded no read of the checks");
        Assertions.assertEquals(ownRead.numOfRowsMax, oneClass.numOfRowsMax, "one class reads more than its own rows");
        Assertions.assertTrue(threeClasses.numOfPathReads > 0, "H2 recorded no read of the checks");
        Assertions.assertEquals(threeClasses.numOfPathReads, thirtyClasses.numOfPathReads);
        Assertions.assertTrue(threeClasses.numOfIdReads <= 3 + 1, threeClasses.numOfIdReads + " id queries");
        Assertions.assertTrue(thirtyClasses.numOfIdReads <= 30 + 1, thirtyClasses.numOfIdReads + " id queries");
    }

    @Test
    public void aRecordSavedAfterTheGroupedReadDecidesTheCheck() throws Exception {
        for (boolean isSavedByTheSameStorer : new boolean[] { true, false }) {
            File module = new File(folder, "same" + isSavedByTheSameStorer);
            Files.createDirectory(module.toPath());
            File rootDir = Config.createRootDir(module);
            RegData upToDate = createUpToDateDependency(module, "file");
            RegData outdated = new RegData(upToDate.getURLExternalForm(), "0");
            RegData otherOutdated = new RegData(createUpToDateDependency(module, "other").getURLExternalForm(), "0");
            Storer checker = new Storer(rootDir);
            for (String testClass : Arrays.asList("p.FirstTest", "p.SecondTest", "p.UpToDateTest")) {
                checker.save(testClass, "", Collections.singleton(upToDate));
            }
            checker.save("p.OutdatedTest", "", Collections.singleton(outdated));
            DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(), checker);
            Assertions.assertFalse(analyzer.isClassAffected("p.FirstTest"));
            Assertions.assertFalse(analyzer.isClassAffected("p.SecondTest"));

            Storer saver = isSavedByTheSameStorer ? checker : new Storer(rootDir);
            saver.save("p.UpToDateTest", "", new HashSet<RegData>(Arrays.asList(upToDate, otherOutdated)));
            saver.save("p.OutdatedTest", "", Collections.singleton(upToDate));
            saver.save("p.UnrecordedTest", "", Collections.singleton(upToDate));

            String saved = "saved by the same Storer: " + isSavedByTheSameStorer;
            Assertions.assertTrue(analyzer.isClassAffected("p.UpToDateTest"), saved);
            Assertions.assertFalse(analyzer.isClassAffected("p.OutdatedTest"), saved);
            Assertions.assertFalse(analyzer.isClassAffected("p.UnrecordedTest"), saved);
        }
    }

    @Test
    public void aFailedReadRunsEveryClassCheckedFromIt() throws Exception {
        // The grouped read fails: the third class lacks a checksum.
        Storer storer = new Storer(Config.createRootDir(folder));
        RegData ofThird = saveThreeClasses(folder, storer);
        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(), storer);
        Assertions.assertFalse(analyzer.isClassAffected("p.FirstTest"));
        try (Connection connection = openAsAnotherJvm(";NON_KEYWORDS=VALUE");
                Statement statement = connection.createStatement()) {
            Assertions.assertEquals(1,
                    statement.executeUpdate("DELETE FROM Checksum WHERE value = '" + ofThird.getHash() + "'"));
        }

        Assertions.assertTrue(analyzer.isClassAffected("p.SecondTest"), "its grouped read failed");
        Assertions.assertTrue(analyzer.isClassAffected("p.ThirdTest"));
        Assertions.assertEquals(2, warnings.toString().split("WARNING: Cocounit", -1).length, warnings.toString());

        // The query after a good grouped read fails.
        File module = new File(folder, "text");
        Files.createDirectory(module.toPath());
        Storer textStorer = new Storer(Config.createRootDir(module));
        saveThreeClasses(module, textStorer);
        DependencyAnalyzer textAnalyzer = new DependencyAnalyzer(Config.createHasher(), textStorer);
        Assertions.assertFalse(textAnalyzer.isClassAffected("p.FirstTest"));
        Assertions.assertFalse(textAnalyzer.isClassAffected("p.SecondTest"));
        Files.write(new File(module, "cocounit.mv.db").toPath(), "not a database".getBytes(StandardCharsets.UTF_8));

        Assertions.assertTrue(textAnalyzer.isClassAffected("p.ThirdTest"));
        Assertions.assertEquals(3, warnings.toString().split("WARNING: Cocounit", -1).length, warnings.toString());
    }

    /** Each class gets its own file; returns the dependency of the third. */
    private static RegData saveThreeClasses(File module, Storer storer) throws Exception {
        RegData dependency = null;
        for (String name : Arrays.asList("First", "Second", "Third")) {
            dependency = createUpToDateDependency(module, name);
            storer.save("p." + name + "Test", "", Collections.singleton(dependency));
        }
        return dependency;
    }

    /** Checks the classes as a new test JVM does. */
    private static void assertNoneAffected(File rootDir, List<String> testClasses) {
        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(), new Storer(rootDir));
        for (String testClass : testClasses) {
            Assertions.assertFalse(analyzer.isClassAffected(testClass), testClass);
        }
    }

    /** What H2 ran on the table Dependency. */
    private static final class DependencyReads {
        private int numOfPathReads;
        private int numOfIdReads;
        private int numOfRowsMax;
    }

    private static DependencyReads readDependencies(Statement server, Runnable loads) throws SQLException {
        // Switching the statistics off clears them.
        server.execute("SET QUERY_STATISTICS FALSE");
        server.execute("SET QUERY_STATISTICS TRUE");
        loads.run();
        DependencyReads reads = new DependencyReads();
        try (ResultSet result = server.executeQuery("SELECT SQL_STATEMENT, EXECUTION_COUNT, MAX_ROW_COUNT"
                + " FROM INFORMATION_SCHEMA.QUERY_STATISTICS")) {
            while (result.next()) {
                String sql = result.getString(1);
                if (!sql.contains("Dependency")) {
                    continue;
                }
                if (sql.contains("JOIN File ")) {
                    reads.numOfPathReads += result.getInt(2);
                } else {
                    reads.numOfIdReads += result.getInt(2);
                }
                reads.numOfRowsMax = Math.max(reads.numOfRowsMax, result.getInt(3));
            }
        }
        return reads;
    }

    /** Writes a file whose content is its name. */
    private static RegData createUpToDateDependency(File directory, String name) throws Exception {
        File file = new File(directory, name + ".txt");
        Files.write(file.toPath(), name.getBytes(StandardCharsets.UTF_8));
        String externalForm = file.toURI().toURL().toExternalForm();
        return new RegData(externalForm, Config.createHasher().hashURL(externalForm));
    }

    @Test
    public void onlyAChangedOutcomeIsWritten() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer storer = new Storer(rootDir);

        storer.saveOutcome("p.ATest", false);
        Assertions.assertFalse(new File(folder, "cocounit.mv.db").exists());

        storer.saveOutcome("p.ATest", true);
        Assertions.assertEquals(Arrays.asList("p.ATest"), storer.loadFailingClasses());

        storer.saveOutcome("p.ATest", false);
        Assertions.assertEquals(new ArrayList<String>(), storer.loadFailingClasses());
    }

    @Test
    public void aSaveOutlivesTheJvmThatServedIt() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        CountDownLatch reached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Set<RegData> dependencies = blockingDependencies(reached, release);
        Thread saver = new Thread(() -> storer.save("p.ATest", "", dependencies));
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE")) {
            saver.start();
            Assertions.assertTrue(reached.await(30, TimeUnit.SECONDS), "the save never started");
            server.createStatement().execute("SHUTDOWN");
        } finally {
            release.countDown();
            saver.join();
        }

        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
        Assertions.assertEquals(10, new Storer(Config.createRootDir(folder)).load("p.ATest", "").size());
    }

    @Test
    public void aSaveWaitsForAJvmStillOpeningTheFile() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        Set<RegData> dependencies = createDependencies(10);
        Thread saver = new Thread(() -> storer.save("p.ATest", "", dependencies));
        // Lock-file timing exception: see docs/testing.md.
        try (Connection opening = openAsAnotherJvm(";FILE_LOCK=FILE")) {
            Assertions.assertTrue(new File(folder, "cocounit.lock.db")
                    .setLastModified(System.currentTimeMillis() - 60000));
            saver.start();
            Thread.sleep(3000);
        } finally {
            saver.join();
        }

        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
        Assertions.assertEquals(10, new Storer(Config.createRootDir(folder)).load("p.ATest", "").size());
    }

    @Test
    public void aStaleLockFileOfAKilledServerKeepsTheSave() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        storer.save("p.ATest", "", createDependencies(10));
        File lock = new File(folder, "cocounit.lock.db");
        File killed = new File(folder, "killed.lock.db");
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE")) {
            Files.copy(lock.toPath(), killed.toPath());
        }
        Files.move(killed.toPath(), lock.toPath(), StandardCopyOption.REPLACE_EXISTING);
        // Lock-file timing exception: see docs/testing.md.
        Assertions.assertTrue(lock.setLastModified(System.currentTimeMillis() - 60000));

        storer.save("p.BTest", "", createDependencies(10));

        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
        Storer next = new Storer(Config.createRootDir(folder));
        Assertions.assertEquals(10, next.load("p.ATest", "").size());
        Assertions.assertEquals(10, next.load("p.BTest", "").size());
    }

    @Test
    public void theSaveServerRefusesOtherMachines() throws Exception {
        List<InetAddress> otherAddresses = new ArrayList<InetAddress>();
        for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!networkInterface.isUp()) {
                continue;
            }
            for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                if (!address.isLoopbackAddress()) {
                    otherAddresses.add(address);
                }
            }
        }
        Assumptions.assumeFalse(otherAddresses.isEmpty(), "no network address");
        Storer storer = new Storer(Config.createRootDir(folder));
        CountDownLatch reached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Set<RegData> dependencies = blockingDependencies(reached, release);
        Thread saver = new Thread(() -> storer.save("p.ATest", "", dependencies));
        saver.start();
        Assertions.assertTrue(reached.await(30, TimeUnit.SECONDS), "the save never started");
        try {
            Properties lock = new Properties();
            try (InputStream input = new FileInputStream(new File(folder, "cocounit.lock.db"))) {
                lock.load(input);
            }
            String server = lock.getProperty("server");
            int colon = server.lastIndexOf(':');
            Assertions.assertTrue(InetAddress.getByName(server.substring(0, colon)).isLoopbackAddress(), server);
            int port = Integer.parseInt(server.substring(colon + 1));
            for (InetAddress address : otherAddresses) {
                Assertions.assertThrows(ConnectException.class, () -> new Socket(address, port).close(),
                        address.toString());
            }
        } finally {
            release.countDown();
            saver.join();
        }
    }

    /** Ten dependencies whose first iteration waits for the release. */
    private Set<RegData> blockingDependencies(CountDownLatch reached, CountDownLatch release) throws Exception {
        Set<RegData> dependencies = createDependencies(10);
        return new AbstractSet<RegData>() {
            @Override
            public Iterator<RegData> iterator() {
                reached.countDown();
                try {
                    release.await();
                } catch (InterruptedException ex) {
                    throw new IllegalStateException(ex);
                }
                return dependencies.iterator();
            }

            @Override
            public int size() {
                return dependencies.size();
            }
        };
    }

    /** The file's size over that of a compacted copy. The copy overwrites {@code folder/cocounit.mv.db}. */
    private double sizeOverCompacted(File database) throws Exception {
        File copy = new File(folder, "cocounit.mv.db");
        Files.copy(database.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
        try (Connection compacting = openAsAnotherJvm(";IFEXISTS=TRUE")) {
            compacting.createStatement().execute("SHUTDOWN COMPACT");
        }
        return (double) database.length() / copy.length();
    }

    @Test
    public void anUnusableDatabaseIsWarnedOncePerBuildAndDatabase() throws Exception {
        File a = new File(folder, "a");
        File b = new File(folder, "b");
        Assertions.assertTrue(new File(a, "cocounit.mv.db").mkdirs() && new File(b, "cocounit.mv.db").mkdirs());
        List<Storer> storers = new ArrayList<Storer>();
        String beforeRelease;
        try {
            for (File module : Arrays.asList(a, a, b)) {
                storers.add(new Storer(Config.createRootDir(module)));
            }
            storers.forEach(Storer::turnOffIfUnusable);
            beforeRelease = warnings.toString();
            Storer.release();
            Storer nextBuild = new Storer(Config.createRootDir(a));
            nextBuild.turnOffIfUnusable();
            storers.add(nextBuild);
        } finally {
            Storer.release();
        }

        Assertions.assertEquals(3, beforeRelease.split("WARNING: Cocounit cannot use", -1).length, beforeRelease);
        Assertions.assertTrue(beforeRelease.contains(new File(b, "cocounit.mv.db").getPath()), beforeRelease);
        Assertions.assertEquals(4, warnings.toString().split("WARNING: Cocounit cannot use", -1).length,
                warnings.toString());
        for (Storer storer : storers) {
            Assertions.assertTrue(storer.isOff());
        }
    }

    @Test
    public void onlyADatabaseWithAnUnreadablePageIsDeleted() throws Exception {
        File rootDir = Config.createRootDir(folder);
        File database = new File(folder, "cocounit.mv.db");
        try (Connection filling = openAsAnotherJvm(";NON_KEYWORDS=VALUE")) {
            Statement statement = filling.createStatement();
            createTables(statement);
            for (String insert : Arrays.asList("Segment(parentId, name, kind) SELECT X, X, 'DIRECTORY'",
                    "File(segmentId, name, kind) SELECT X, X, 'CLASS'", "Checksum(fileId, value) SELECT X, X",
                    "Test(className, methodName) SELECT 'p.Test' || X, ''",
                    "Constant(name, value) SELECT 'p.K.NAME' || X, 'I ' || X",
                    "UnsavedRecord(className, build) SELECT 'p.Test' || X, ''",
                    "Dependency(testId, checksumId) SELECT X, X")) {
                statement.execute("INSERT INTO " + insert + " FROM SYSTEM_RANGE(1, 1000)");
            }
            statement.execute("SHUTDOWN COMPACT");
        }
        byte[] healthy = Files.readAllBytes(database.toPath());
        Map<String, Integer> pages = new TreeMap<String, Integer>();
        try (Connection reading = openAsAnotherJvm(";ACCESS_MODE_DATA=r;NON_KEYWORDS=VALUE")) {
            Object store = call(call(call(call(reading, "getSession"), "getDatabase"), "getStore"), "getMvStore");
            Method getPageOffset = Class.forName("org.h2.mvstore.DataUtils", true, reading.getClass().getClassLoader())
                    .getMethod("getPageOffset", long.class);
            for (Map.Entry<?, ?> tree : ((Map<?, ?>) call(store, "getMetaMap")).entrySet()) {
                String name = (String) tree.getKey();
                if (name.startsWith("name.table.") || name.startsWith("name.index.")) {
                    Object map = call(store, "getMap", Integer.parseInt((String) tree.getValue(), 16));
                    Object position = call(call(map, "getRootPage"), "getChildPagePos", 0);
                    // A compacted file has one chunk, after two header blocks.
                    pages.put(name, 8192 + (Integer) getPageOffset.invoke(null, position));
                }
            }
        }
        // Seven tables, their unique indexes and H2's own catalog.
        Assertions.assertEquals(15, pages.size(), pages.toString());

        List<String> kept = new ArrayList<String>();
        try {
            Assertions.assertEquals(1000, new Storer(rootDir).loadTestClasses().size());
            try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE")) {
                Assertions.assertEquals(1000, new Storer(rootDir).loadTestClasses().size());
            }
            Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
            try (Connection holder = openAsAnotherJvm(";NON_KEYWORDS=VALUE")) {
                new Storer(rootDir).loadTestClasses();
            }
            Assertions.assertTrue(warnings.toString().contains("WARNING: Cocounit cannot use"), warnings.toString());
            Assertions.assertFalse(warnings.toString().contains("damaged"), warnings.toString());
            Assertions.assertTrue(database.exists(), warnings.toString());

            for (Map.Entry<String, Integer> page : pages.entrySet()) {
                // A kept file may stay locked: one directory per tree.
                File damaged = new File(folder, page.getKey() + "/cocounit.mv.db");
                int from = page.getValue();
                byte[] bytes = healthy.clone();
                // A page starts with its length.
                Arrays.fill(bytes, from, from + ByteBuffer.wrap(healthy).getInt(from), (byte) 0);
                Files.createDirectory(damaged.getParentFile().toPath());
                Files.write(damaged.toPath(), bytes);
                warnings.reset();
                new Storer(Config.createRootDir(damaged.getParentFile())).loadTestClasses();
                if (damaged.exists() || !warnings.toString().contains("it deletes it")) {
                    kept.add(page.getKey());
                }
            }
        } finally {
            Storer.release();
        }
        Assertions.assertEquals(new ArrayList<String>(), kept);
    }

    @Test
    public void aChangedOrRemovedConstantIsNamedOnce() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer storer = new Storer(rootDir);
        Map<String, String> before = new LinkedHashMap<String, String>();
        before.put("p.K.RETYPED", "I 1");
        before.put("p.K.CHANGED", "Ljava/lang/String; first");
        before.put("p.K.KEPT", "I 1");
        before.put("p.K$In.REMOVED", "J 1");
        Map<String, String> after = new LinkedHashMap<String, String>(before);
        after.put("p.K.RETYPED", "J 1");
        after.put("p.K.CHANGED", "Ljava/lang/String; second");
        after.put("p.K.ADDED", "I 1");
        after.remove("p.K$In.REMOVED");

        List<String> first = storer.replaceConstants(before);
        List<String> second = storer.replaceConstants(after);
        List<String> third = new Storer(rootDir).replaceConstants(after);

        Assertions.assertEquals(Collections.emptyList(), first);
        Assertions.assertEquals(Arrays.asList("p.K$In.REMOVED", "p.K.CHANGED", "p.K.RETYPED"), second);
        Assertions.assertEquals(Collections.emptyList(), third);
        Assertions.assertTrue(storer.holdsOnlyConstants());
        storer.save("p.ATest", "", createDependencies(1));
        Assertions.assertFalse(storer.holdsOnlyConstants());
    }

    @Test
    public void aLongOrUnprintableConstantIsComparedExactly() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        // The longest constant a class file holds.
        char[] longest = new char[65535];
        Arrays.fill(longest, 'a');
        Map<String, String> constants = new HashMap<String, String>();
        constants.put("p.K.NUL", "Ljava/lang/String; a\0b");
        constants.put("p.K.SURROGATE", "Ljava/lang/String; \ud800");
        constants.put("p.K.ZERO_WIDTH_SPACE", "Ljava/lang/String; a\u200bb");
        constants.put("p.K.LONGEST", "Ljava/lang/String; " + new String(longest));

        Assertions.assertEquals(Collections.emptyList(), storer.replaceConstants(constants));
        Assertions.assertEquals(Collections.emptyList(), storer.replaceConstants(constants));
        longest[longest.length - 1] = 'b';
        constants.put("p.K.LONGEST", "Ljava/lang/String; " + new String(longest));
        Assertions.assertEquals(Arrays.asList("p.K.LONGEST"), storer.replaceConstants(constants));
    }

    @Test
    public void aDatabaseWithoutConstantsKeepsItsDependencies() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Set<RegData> dependencies = createDependencies(2);
        new Storer(rootDir).save("p.ATest", "", dependencies);
        try (Connection connection = openAsAnotherJvm(";NON_KEYWORDS=VALUE");
                Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE Constant");
        }

        Assertions.assertFalse(new Storer(rootDir).holdsOnlyConstants());
        Assertions.assertEquals("", warnings.toString());
        Storer storer = new Storer(rootDir);
        Assertions.assertEquals(Collections.emptyList(),
                storer.replaceConstants(Collections.singletonMap("p.K.NAME", "I 1")));
        Assertions.assertEquals(Arrays.asList("p.K.NAME"),
                storer.replaceConstants(Collections.singletonMap("p.K.NAME", "I 2")));
        Assertions.assertEquals(Arrays.asList("p.K.NAME"),
                storer.replaceConstants(Collections.<String, String>emptyMap()));
        Assertions.assertEquals(toTexts(dependencies), toTexts(storer.load("p.ATest", "")));
    }

    @Test
    public void anUnusableDatabaseNamesNoConstant() throws Exception {
        // H2's failed open can keep a file locked: one directory per cause.
        File text = createDatabaseWithAConstant("text");
        Files.write(text.toPath(), "not a database".getBytes(StandardCharsets.UTF_8));
        File directory = createDatabaseWithAConstant("directory");
        Files.delete(directory.toPath());
        Files.createDirectory(directory.toPath());

        for (File database : Arrays.asList(text, directory)) {
            File rootDir = Config.createRootDir(database.getParentFile());
            Assertions.assertFalse(new Storer(rootDir).holdsOnlyConstants(), database.getPath());
            Assertions.assertEquals(Collections.emptyList(),
                    new Storer(rootDir).replaceConstants(Collections.<String, String>emptyMap()), database.getPath());
        }
        Assertions.assertEquals("", warnings.toString());
    }

    private File createDatabaseWithAConstant(String module) throws Exception {
        File database = new File(folder, module + "/cocounit.mv.db");
        Files.createDirectory(database.getParentFile().toPath());
        Storer storer = new Storer(Config.createRootDir(database.getParentFile()));
        storer.replaceConstants(Collections.singletonMap("p.K.NAME", "I 1"));
        Assertions.assertTrue(storer.holdsOnlyConstants(), "the constant is not stored");
        return database;
    }

    /** Calls an H2 method; the test class path lacks H2. */
    private static Object call(Object target, String name, Object... arguments) throws Exception {
        for (Method method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == arguments.length) {
                // H2's page classes are private.
                method.setAccessible(true);
                return method.invoke(target, arguments);
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static void createTables(Statement statement) throws Exception {
        statement.execute(new String(FileUtil.loadBytes(Storer.class.getResourceAsStream("schema.sql")),
                StandardCharsets.UTF_8));
    }

    /** Opens the database as another JVM, through another class loader. */
    private Connection openAsAnotherJvm(String settings) throws Exception {
        URL h2 = new URL(Types.getResource(Storer.class), "../h2/");
        ClassLoader loader = new URLClassLoader(new URL[] { h2 }, Driver.class.getClassLoader());
        String bindAddress = System.setProperty("h2.bindAddress", "127.0.0.1");
        try {
            Class.forName("org.h2.engine.SysProperties", true, loader);
        } finally {
            if (bindAddress == null) {
                System.clearProperty("h2.bindAddress");
            } else {
                System.setProperty("h2.bindAddress", bindAddress);
            }
        }
        return (Connection) Class.forName("org.h2.jdbc.JdbcConnection", true, loader)
                .getConstructor(String.class, Properties.class, String.class, Object.class, boolean.class)
                .newInstance("jdbc:h2:file:" + new File(folder, "cocounit") + settings, new Properties(), "", "", false);
    }

    /** RegData has no equals; its text holds URL and checksum. */
    private static Set<String> toTexts(Collection<RegData> dependencies) {
        return dependencies.stream().map(RegData::toString).collect(Collectors.toSet());
    }

    private Set<RegData> createDependencies(int count) throws Exception {
        String directory = folder.toURI().toString();
        Set<RegData> dependencies = new HashSet<RegData>();
        for (int i = 0; i < count; i++) {
            dependencies.add(new RegData(directory + "target/classes/p/Dependency" + i + ".class", "123456789" + i));
        }
        return dependencies;
    }
}
