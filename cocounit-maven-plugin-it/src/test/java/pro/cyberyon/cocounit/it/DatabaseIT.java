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
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteJDBCLoader;
import org.sqlite.util.LibraryLoaderUtil;

import pro.cyberyon.cocounit.data.RegData;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.it.util.CocounitPaths;
import pro.cyberyon.cocounit.util.FileUtil;

public class DatabaseIT extends AbstractSurefireIT {

    private static final String DATABASE = "database";

    private static final boolean JAVA_24_OR_LATER = !System.getProperty("java.specification.version").startsWith("1.")
            && Integer.parseInt(System.getProperty("java.specification.version")) >= 24;

    /** Surefire already sets "-ea". */
    private static final String ARG_LINE = "-DargLine="
            + (JAVA_24_OR_LATER ? "--enable-native-access=ALL-UNNAMED" : "-ea");

    @Test
    public void aClientFindsTheTestClassesOfAClass() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), DATABASE);
        File project = getTestDir(DATABASE);
        executeCleanTestStep(DATABASE, 0, 3);

        String readme = new String(Files.readAllBytes(Paths.get("../README.md")), StandardCharsets.UTF_8);
        String sql = readme.split("```sql")[1].split("```")[0];

        File database = new File(project, "application/.cocounit/cocounit.db");
        Assertions.assertEquals(Arrays.asList("p.ATest", "p.BTest"), query(database, sql));
    }

    @Test
    public void onlyTheDatabaseIsLeftAfterClean() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), "junit5-failing");
        File dotCocounit = new File(getTestDir("junit5-failing"), ".cocounit");
        Files.createDirectories(dotCocounit.toPath());
        Files.write(new File(dotCocounit, "p.OldTest.clz").toPath(), "old".getBytes(StandardCharsets.UTF_8));

        executeCleanStep("junit5-failing", "cocounit:clean");
        executeCleanTestStep("junit5-failing", 1, 4, "-Dcocounit.forcefailing=true");

        Assertions.assertEquals(Arrays.asList("cocounit.db"), Arrays.asList(dotCocounit.list()));
    }

    @Test
    public void theOtherTestClassStillRuns() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), DATABASE);
        File project = getTestDir(DATABASE);
        File shared = new File(project, "library/src/main/java/p/Shared.java");
        String original = new String(Files.readAllBytes(shared.toPath()), StandardCharsets.UTF_8);
        // The module "library" has no test class.
        String allowNoTests = "-Dsurefire.failIfNoSpecifiedTests=false";
        try {
            executeCleanTestStep(DATABASE, 0, 3);

            Files.write(shared.toPath(), original.replace("return 1;", "return 2;").getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep(DATABASE, 0, 1, "-Dtest=ATest", allowNoTests);
            executeCleanTestStep(DATABASE, 0, 1);

            Files.write(shared.toPath(), original.replace("return 1;", "return 3;").getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep(DATABASE, 0, 1, "-Dtest=ATest", allowNoTests);
            executeCleanTestStep(DATABASE, 0, 1, "-Dtest=ATest,BTest", allowNoTests);
        } finally {
            Files.write(shared.toPath(), original.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    public void severalTestJvmsAndTheProjectsOwnDriver() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), DATABASE);
        File project = getTestDir(DATABASE);
        File database = new File(project, "application/.cocounit/cocounit.db");
        String ownFiles = "SELECT name FROM File WHERE name = 'cocounit.db' OR name LIKE 'cocounit-core%'"
                + " UNION ALL SELECT name FROM Segment WHERE name = 'cocounit.db' OR name LIKE 'cocounit-core%'";

        executeCleanTestStep(DATABASE, 0, 3, "-DforkCount=3", "-DreuseForks=false");
        Assertions.assertEquals(new ArrayList<String>(), query(database, ownFiles));
        executeCleanTestStep(DATABASE, 0, 0, "-DforkCount=3", "-DreuseForks=false");
        if (!JAVA_24_OR_LATER) {
            executeCleanTestStep(DATABASE, 0, 3, "-Dcocounit.tracking=db,jar", "-Dcocounit.forceall=true");
            Assertions.assertEquals(new ArrayList<String>(), query(database, ownFiles));
        }
    }

    @Test
    public void everyBuildUsesOneNativeLibrary() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), DATABASE);
        File library = getNativeLibrary();
        File directory = library.getParentFile();
        byte[] packaged = FileUtil.loadBytes(SQLiteJDBCLoader.class.getResource(getLibraryResource()));
        Path older = new File(directory, "3.0.0" + getLibraryResource().replace('/', '-')).toPath();
        Files.deleteIfExists(library.toPath());
        try {
            Files.write(older, "older".getBytes(StandardCharsets.UTF_8));

            String output = executeCleanTestStep(DATABASE, 0, 3, "-DforkCount=3", "-DreuseForks=false", ARG_LINE);
            long lastModified = library.lastModified();
            executeCleanTestStep(DATABASE, 0, 0, "-DforkCount=3", "-DreuseForks=false", ARG_LINE);

            assertNoWarning(output);
            Assertions.assertArrayEquals(packaged, Files.readAllBytes(library.toPath()));
            Assertions.assertEquals(lastModified, library.lastModified());
            Assertions.assertArrayEquals(new String[] { library.getName() },
                    directory.list((parent, name) -> name.startsWith(SQLiteJDBCLoader.getVersion())));
            Assertions.assertEquals("older", new String(Files.readAllBytes(older), StandardCharsets.UTF_8));
            Assertions.assertArrayEquals(new String[] { "cocounit.db" },
                    new File(getTestDir(DATABASE), "application/.cocounit").list());
        } finally {
            Files.deleteIfExists(older);
        }
    }

    @Test
    public void aKilledTestJvmLeavesNoTemporaryFile() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), "junit5-jupiter");
        Path source = new File(getTestDir("junit5-jupiter"), "src/main/java/p/A.java").toPath();
        String original = new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
        Path temporary = Files.createTempDirectory(Paths.get("target").toAbsolutePath(), "temporary");
        executeCleanTestStep("junit5-jupiter", 0, 5);
        try {
            Files.write(source, original.replace("return 1;", "Runtime.getRuntime().halt(1); return 1;")
                    .getBytes(StandardCharsets.UTF_8));
            executeCleanTestStep("junit5-jupiter", 1, 0, "-DargLine=-Djava.io.tmpdir=" + temporary);

            Assertions.assertArrayEquals(new String[0],
                    temporary.toFile().list((parent, name) -> name.startsWith("sqlite-")));
        } finally {
            Files.write(source, original.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    public void anUnusableNativeLibraryShowsNothing() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), "junit5-jupiter");
        Path library = getNativeLibrary().toPath();
        Files.deleteIfExists(library);
        Files.createDirectory(library);
        try {
            String output = executeCleanTestStep("junit5-jupiter", 0, 5, ARG_LINE);
            executeCleanTestStep("junit5-jupiter", 0, 0, ARG_LINE);

            assertNoWarning(output);
        } finally {
            Files.delete(library);
        }
    }

    @Test
    public void aMovedProjectRunsNoTest() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), DATABASE);
        File project = getTestDir(DATABASE);
        File deeper = new File(new File(project.getParentFile(), "deeper"), project.getName());
        executeCleanTestStep(DATABASE, 0, 3);

        Files.createDirectories(deeper.getParentFile().toPath());
        Files.move(project.toPath(), deeper.toPath());
        try {
            executeCleanTestStep("deeper/" + DATABASE, 0, 0);
            File database = new File(deeper, "application/.cocounit/cocounit.db");
            Assertions.assertEquals(new ArrayList<String>(), query(database,
                    "SELECT name FROM Segment WHERE kind = 'ROOT' AND name IN ('file:', 'jar:file:')"));
        } finally {
            Files.move(deeper.toPath(), project.toPath());
            Files.delete(deeper.getParentFile().toPath());
        }
    }

    @Test
    public void theTestOutputShowsNoNewWarning() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), "junit5-jupiter");
        String[] options = { "-Dcocounit.methodselection=true", "-Dcocounit.forcefailing=true",
                "-Dcocounit.xargs=dependencies.format=PREFIX_TXT", ARG_LINE };

        String first = executeCleanTestStep("junit5-jupiter", 0, 5, options);
        String second = executeCleanTestStep("junit5-jupiter", 0, 0, options);

        Assertions.assertFalse(first.contains("WARNING: Cocounit"), first);
        Assertions.assertFalse(second.contains("WARNING: Cocounit"), second);
        assertNoWarning(first);
    }

    @Test
    public void anUnreadableDatabaseRunsAllTests() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), "junit5-jupiter");
        File project = getTestDir("junit5-jupiter");
        File database = new File(project, ".cocounit/cocounit.db");
        executeCleanTestStep("junit5-jupiter", 0, 5);

        try (RandomAccessFile file = new RandomAccessFile(database, "rw")) {
            byte[] garbage = new byte[8192];
            Arrays.fill(garbage, (byte) 0x5A);
            file.seek(Math.max(0, file.length() / 2 - 4096));
            file.write(garbage);
        }
        executeCleanTestStep("junit5-jupiter", 0, 5);

        try (RandomAccessFile file = new RandomAccessFile(database, "rw")) {
            file.setLength(file.length() / 2);
        }
        executeCleanTestStep("junit5-jupiter", 0, 5);

        try (RandomAccessFile file = new RandomAccessFile(database, "rw")) {
            file.setLength(0);
        }
        executeCleanTestStep("junit5-jupiter", 0, 5);

        String locked;
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
                Statement statement = connection.createStatement()) {
            statement.execute("BEGIN EXCLUSIVE");
            locked = executeCleanTestStep("junit5-jupiter", 0, 5, "-Dcocounit.forcefailing=true");
        }
        Assertions.assertTrue(locked.contains("WARNING: Cocounit"), locked);
        String beforeTests = locked.substring(0, locked.indexOf("T E S T S"));
        Assertions.assertEquals(2, beforeTests.split("WARNING: Cocounit", -1).length, beforeTests);

        String unsupported = executeCleanTestStep("junit5-jupiter", 0, 5, "-Dorg.sqlite.osinfo.architecture=none");
        Assertions.assertTrue(unsupported.contains("WARNING: Cocounit"), unsupported);

        if (JAVA_24_OR_LATER) {
            executeCleanStep("junit5-jupiter", "cocounit:clean");
            String firstRefused = executeCleanTestStep("junit5-jupiter", 0, 5, "-DargLine=--illegal-native-access=deny");
            Assertions.assertTrue(firstRefused.contains("WARNING: Cocounit"), firstRefused);
            String secondRefused = executeCleanTestStep("junit5-jupiter", 0, 5, "-DargLine=--illegal-native-access=deny");
            Assertions.assertTrue(secondRefused.contains("WARNING: Cocounit"), secondRefused);
        }
    }

    @Test
    public void aKilledTestJvmLosesNoDependency() throws Exception {
        CocounitPaths.removeCocounitDirectories(getClass(), DATABASE);
        File project = getTestDir(DATABASE);
        File dotCocounit = new File(project, "application/.cocounit");
        File shared = new File(project, "library/src/main/java/p/Shared.java");
        String original = new String(Files.readAllBytes(shared.toPath()), StandardCharsets.UTF_8);
        executeCleanTestStep(DATABASE, 0, 3, "-DforkCount=3", "-DreuseForks=false");

        Process writer = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                System.getProperty("java.class.path"), DatabaseWriter.class.getName(), dotCocounit.getPath())
                .inheritIO().start();
        Assertions.assertEquals(DatabaseWriter.KILLED, writer.waitFor());
        Assertions.assertTrue(new File(dotCocounit, "cocounit.db-journal").exists());

        try {
            Files.write(shared.toPath(), original.replace("return 1;", "return 2;").getBytes(StandardCharsets.UTF_8));
            String output = executeCleanTestStep(DATABASE, 0, 2);
            Assertions.assertFalse(output.contains("WARNING: Cocounit"), output);
            Assertions.assertEquals(Arrays.asList("cocounit.db"), Arrays.asList(dotCocounit.list()));
        } finally {
            Files.write(shared.toPath(), original.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A JVM killed while it saves the dependencies of DriverTest. */
    public static class DatabaseWriter {

        private static final int KILLED = 42;

        public static void main(String[] args) {
            final int count = 30000;
            new Storer(new File(args[0])).save("p.DriverTest", "", new AbstractSet<RegData>() {
                @Override
                public Iterator<RegData> iterator() {
                    return IntStream.rangeClosed(1, count).mapToObj(i -> {
                        if (i == count) {
                            Runtime.getRuntime().halt(KILLED);
                        }
                        return new RegData("file:/p/Dependency" + i + ".class", "1");
                    }).iterator();
                }

                @Override
                public int size() {
                    return count;
                }
            });
        }
    }

    // INTERNAL

    /** The copy that Cocounit keeps in the local Maven repository. */
    private static File getNativeLibrary() throws Exception {
        File jar = new File(SQLiteJDBCLoader.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        File repository = jar.getParentFile().getParentFile().getParentFile().getParentFile().getParentFile();
        return new File(repository, "pro/cyberyon/cocounit/cocounit-core/" + SQLiteJDBCLoader.getVersion()
                + getLibraryResource().replace('/', '-'));
    }

    private static String getLibraryResource() {
        return LibraryLoaderUtil.getNativeLibResourcePath() + "/" + LibraryLoaderUtil.getNativeLibName();
    }

    private static void assertNoWarning(String output) {
        String testOutput = output.substring(output.indexOf("T E S T S"));
        Assertions.assertFalse(testOutput.contains("WARN"), testOutput);
        Assertions.assertFalse(testOutput.contains("sqlite"), testOutput);
    }

    /** Returns the first column of a query's rows. */
    private static List<String> query(File database, String sql) throws Exception {
        List<String> values = new ArrayList<String>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
                Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                values.add(result.getString(1));
            }
        }
        return values;
    }
}
