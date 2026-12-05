/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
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
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.util.FileUtil;
import pro.cyberyon.cocounit.util.Types;

/**
 * Reads and writes a module's database.
 */
public final class Storer {

    private static final String DATABASE_FILE_NAME = "cocounit.db";

    private static final String LOCK_TIMEOUT_MS = "10000";

    /** Path of cocounit-core in a Maven repository */
    private static final String CORE_REPOSITORY_PATH = "/pro/cyberyon/cocounit/cocounit-core/";

    private static final String SELECT_DEPENDENCIES = "WITH RECURSIVE Path(id, name) AS ("
            + " SELECT id, name FROM Segment WHERE parentId IS NULL UNION ALL"
            + " SELECT Segment.id, Path.name || '/' || Segment.name"
            + " FROM Path JOIN Segment ON Segment.parentId = Path.id)"
            + " SELECT Path.name || '/' || File.name, Checksum.value, Test.className FROM Test"
            + " JOIN Dependency ON Dependency.testId = Test.id JOIN Checksum ON Checksum.id = Dependency.checksumId"
            + " JOIN File ON File.id = Checksum.fileId JOIN Path ON Path.id = File.segmentId WHERE ";

    private static ClassLoader sDriverLoader;

    private final File mDatabase;

    /** Symbolic root to the URL of its current directory */
    private final Map<String, String> mRoots = new LinkedHashMap<String, String>();

    private boolean mIsOff;

    /**
     * Constructor; opens nothing.
     */
    public Storer(File rootDir) {
        this.mDatabase = new File(rootDir.getAbsoluteFile(), DATABASE_FILE_NAME);

        String core = Types.getResource(Storer.class).toExternalForm();
        int repositoryEnd = core.lastIndexOf(CORE_REPOSITORY_PATH);
        if (repositoryEnd != -1) {
            mRoots.put("repository:/", core.substring("jar:".length(), repositoryEnd + 1));
        }
        File module = rootDir.getAbsoluteFile().getParentFile();
        mRoots.put("module:/", module.toURI().toString());
        File project = module;
        while (project.getParentFile() != null && new File(project.getParentFile(), "pom.xml").exists()) {
            project = project.getParentFile();
        }
        mRoots.put("project:/", project.toURI().toString());
    }

    /**
     * Returns the dependencies of a test.
     * An empty method name means the test class.
     */
    public synchronized Set<RegData> load(String className, String methodName) {
        return selectDependencies("= ?", className, methodName);
    }

    /**
     * Returns the dependencies of all test methods of a test class.
     */
    public synchronized Set<RegData> loadMethodDependencies(String className) {
        return selectDependencies("<> ''", className);
    }

    /**
     * Removes the dependencies of all test methods of a test class.
     */
    public synchronized void removeMethodDependencies(String className) {
        // @Research(if statement).
        if (mIsOff || mDatabase.length() == 0 || !Config.X_DEPENDENCIES_SAVE_V) {
            return;
        }
        try (Connection connection = open()) {
            update(connection, "DELETE FROM Dependency WHERE testId IN"
                    + " (SELECT id FROM Test WHERE className = ? AND methodName <> '')", className);
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
        }
    }

    /**
     * Replaces the dependencies that {@link #load} returns.
     */
    public synchronized void save(String className, String methodName, Set<RegData> regData) {
        // @Research(if statement).
        if (mIsOff || !Config.X_DEPENDENCIES_SAVE_V) {
            return;
        }
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            begin(statement);
            update(connection, "INSERT OR IGNORE INTO Test(className, methodName) VALUES (?, ?)", className, methodName);
            int testId;
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT id FROM Test WHERE className = ? AND methodName = ?")) {
                testId = selectId(select, className, methodName);
            }
            update(connection, "DELETE FROM Dependency WHERE testId = ?", testId);
            saveDependencies(connection, testId, regData);
            statement.executeUpdate("COMMIT");
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
        }
    }

    /**
     * Returns the test classes, after deleting a corrupted database.
     * No test JVM may be running.
     */
    public synchronized List<String> loadTestClasses() {
        if (isCorrupted() && !mDatabase.delete()) {
            turnOff(new IOException("the file is corrupted and cannot be deleted"));
        }
        return selectNames("SELECT className FROM Test WHERE methodName = '' ORDER BY className");
    }

    /**
     * Returns the test classes of each class dependency's stored path.
     */
    public synchronized Map<String, Set<String>> loadTestClassesByDependency() {
        Map<String, Set<String>> testClasses = new HashMap<String, Set<String>>();
        for (String[] row : select(SELECT_DEPENDENCIES + "Test.methodName = '' AND File.kind = 'CLASS'")) {
            testClasses.computeIfAbsent(row[0], path -> new HashSet<String>()).add(row[2]);
        }
        return testClasses;
    }

    /**
     * Returns the test classes that failed on their last run.
     */
    public synchronized List<String> loadFailingClasses() {
        return selectNames("SELECT className FROM Test WHERE failing = 1 ORDER BY className");
    }

    /**
     * Saves whether the last run of a test class failed.
     */
    public synchronized void saveOutcome(String className, boolean isFailing) {
        // `save` records a class that passes.
        if (mIsOff || !isFailing && !loadFailingClasses().contains(className)) {
            return;
        }
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            begin(statement);
            update(connection, "INSERT INTO Test(className, methodName, failing) VALUES (?, '', ?)"
                    + " ON CONFLICT (className, methodName) DO UPDATE SET failing = excluded.failing"
                    + " WHERE failing <> excluded.failing", className, isFailing ? 1 : 0);
            statement.executeUpdate("COMMIT");
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
        }
    }

    // INTERNAL

    private static void begin(Statement statement) throws IOException, SQLException {
        byte[] schema = FileUtil.loadBytes(Storer.class.getResourceAsStream("schema.sql"));
        statement.executeUpdate("BEGIN IMMEDIATE;" + new String(schema, StandardCharsets.UTF_8));
    }

    private void saveDependencies(Connection connection, int testId, Set<RegData> regData) throws SQLException {
        Map<String, Integer> segmentIds = new HashMap<String, Integer>();
        try (PreparedStatement insertSegment = connection.prepareStatement(
                    "INSERT INTO Segment(parentId, name, kind) SELECT ?1, ?2, ?3 WHERE NOT EXISTS"
                    + " (SELECT 1 FROM Segment WHERE parentId IS ?1 AND name = ?2)");
                PreparedStatement selectSegment = connection.prepareStatement(
                    "SELECT id FROM Segment WHERE parentId IS ? AND name = ?");
                PreparedStatement insertFile = connection.prepareStatement(
                    "INSERT OR IGNORE INTO File(segmentId, name, kind) VALUES (?, ?, ?)");
                PreparedStatement insertChecksum = connection.prepareStatement(
                    "INSERT OR IGNORE INTO Checksum(fileId, value)"
                    + " SELECT id, ?3 FROM File WHERE segmentId = ?1 AND name = ?2");
                PreparedStatement insertDependency = connection.prepareStatement(
                    "INSERT INTO Dependency(testId, checksumId) SELECT ?4, Checksum.id"
                    + " FROM File JOIN Checksum ON Checksum.fileId = File.id"
                    + " WHERE File.segmentId = ?1 AND File.name = ?2 AND Checksum.value = ?3")) {
            for (RegData regDatum : regData) {
                String url = regDatum.getURLExternalForm();
                for (Map.Entry<String, String> root : mRoots.entrySet()) {
                    url = url.replace(root.getValue(), root.getKey());
                }
                int slash = url.lastIndexOf('/');
                String name = url.substring(slash + 1);
                int segmentId = saveSegment(insertSegment, selectSegment, segmentIds, url.substring(0, slash));
                bind(insertFile, segmentId, name, name.endsWith(".class") ? "CLASS" : "DATA").executeUpdate();
                bind(insertChecksum, segmentId, name, regDatum.getHash()).executeUpdate();
                bind(insertDependency, segmentId, name, regDatum.getHash(), testId).executeUpdate();
            }
        }
    }

    private static int saveSegment(PreparedStatement insert, PreparedStatement select, Map<String, Integer> segmentIds,
            String path) throws SQLException {
        Integer id = segmentIds.get(path);
        if (id == null) {
            int slash = path.lastIndexOf('/');
            String name = path.substring(slash + 1);
            Integer parentId = slash == -1 ? null : saveSegment(insert, select, segmentIds, path.substring(0, slash));
            String kind = parentId == null ? "ROOT" : name.endsWith("!") ? "ARCHIVE" : "DIRECTORY";
            bind(insert, parentId, name, kind).executeUpdate();
            id = selectId(select, parentId, name);
            segmentIds.put(path, id);
        }
        return id;
    }

    private boolean isCorrupted() {
        if (mIsOff || mDatabase.length() == 0) {
            return false;
        }
        try (Connection connection = open(); Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
            return !result.next() || !"ok".equals(result.getString(1));
        } catch (Exception | LinkageError ex) {
            // SQLITE_CORRUPT and SQLITE_NOTADB.
            if (ex instanceof SQLException
                    && (((SQLException) ex).getErrorCode() == 11 || ((SQLException) ex).getErrorCode() == 26)) {
                return true;
            }
            turnOff(ex);
            return false;
        }
    }

    private Set<RegData> selectDependencies(String methodCondition, String... parameters) {
        Set<RegData> regData = new HashSet<RegData>();
        String condition = "Test.className = ? AND Test.methodName " + methodCondition;
        for (String[] row : select(SELECT_DEPENDENCIES + condition, parameters)) {
            String url = row[0];
            for (Map.Entry<String, String> root : mRoots.entrySet()) {
                url = url.replace(root.getKey(), root.getValue());
            }
            regData.add(new RegData(url, row[1]));
        }
        return regData;
    }

    private List<String> selectNames(String sql) {
        List<String> names = new ArrayList<String>();
        for (String[] row : select(sql)) {
            names.add(row[0]);
        }
        return names;
    }

    private List<String[]> select(String sql, String... parameters) {
        // Opening a missing file would create it.
        if (mIsOff || mDatabase.length() == 0) {
            return Collections.emptyList();
        }
        List<String[]> rows = new ArrayList<String[]>();
        try (Connection connection = open(); PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = bind(statement, (Object[]) parameters).executeQuery()) {
            int numOfColumns = result.getMetaData().getColumnCount();
            while (result.next()) {
                String[] row = new String[numOfColumns];
                for (int i = 0; i < numOfColumns; i++) {
                    row[i] = result.getString(i + 1);
                }
                rows.add(row);
            }
            return rows;
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
            // Some dependencies without the others would skip affected tests.
            return Collections.emptyList();
        }
    }

    private static void update(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters).executeUpdate();
        }
    }

    private static int selectId(PreparedStatement select, Object... parameters) throws SQLException {
        try (ResultSet result = bind(select, parameters).executeQuery()) {
            result.next();
            return result.getInt(1);
        }
    }

    private static PreparedStatement bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            statement.setObject(i + 1, parameters[i]);
        }
        return statement;
    }

    /** DriverManager would load the project's drivers too early. */
    private Connection open() throws Exception {
        mDatabase.getParentFile().mkdirs();
        Properties properties = new Properties();
        properties.setProperty("busy_timeout", LOCK_TIMEOUT_MS);
        try {
            return (Connection) Class.forName("org.sqlite.jdbc4.JDBC4Connection", true, getDriverLoader())
                    .getConstructor(String.class, String.class, Properties.class)
                    .newInstance("jdbc:sqlite:" + mDatabase, mDatabase.getPath(), properties);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Exception) {
                throw (Exception) ex.getCause();
            }
            throw new SQLException(ex.getCause());
        }
    }

    private static synchronized ClassLoader getDriverLoader() throws MalformedURLException {
        if (sDriverLoader == null) {
            URL storer = Types.getResource(Storer.class);
            URL[] directories = { new URL(storer, "../sqlite/"), new URL(storer, "../../../../") };
            sDriverLoader = new URLClassLoader(directories, Driver.class.getClassLoader());
            try {
                loadLibrary(storer.toExternalForm());
            } catch (Exception | LinkageError ex) {
                // The driver extracts a temporary library instead.
            }
        }
        return sDriverLoader;
    }

    /** Creates the kept copy of the native library if needed. */
    private static void loadLibrary(String storer) throws Exception {
        int repositoryEnd = storer.lastIndexOf(CORE_REPOSITORY_PATH);
        if (repositoryEnd == -1) {
            return;
        }
        String directory = storer.substring("jar:".length(), repositoryEnd + CORE_REPOSITORY_PATH.length());
        Class<?> driver = Class.forName("org.sqlite.SQLiteJDBCLoader", true, sDriverLoader);
        Class<?> names = Class.forName("org.sqlite.util.LibraryLoaderUtil", true, sDriverLoader);
        String resource = names.getMethod("getNativeLibResourcePath").invoke(null) + "/"
                + names.getMethod("getNativeLibName").invoke(null);
        File library = new File(new File(new URI(directory)),
                (driver.getMethod("getVersion").invoke(null) + resource).replace('/', '-'));
        if (!library.exists()) {
            File partial = File.createTempFile("sqlite", null, library.getParentFile());
            try (InputStream input = driver.getResourceAsStream(resource)) {
                Files.copy(input, partial.toPath(), StandardCopyOption.REPLACE_EXISTING);
                // On Windows, fails if another JVM was faster.
                partial.renameTo(library);
            } finally {
                partial.delete();
            }
        }
        // On Linux, the JVM warns before loading a non-ELF path.
        if (!library.isFile()) {
            return;
        }
        Field extracted = driver.getDeclaredField("extracted");
        extracted.setAccessible(true);
        Class.forName(LibraryLoader.class.getName(), true, sDriverLoader).getMethod("load", String.class)
                .invoke(null, library.getPath());
        extracted.set(null, true);
    }

    /** The JVM ties a native library to its caller's loader. */
    public static final class LibraryLoader {
        public static void load(String path) {
            System.load(path);
        }
    }

    private void turnOff(Throwable cause) {
        mIsOff = true;
        System.err.println("WARNING: Cocounit cannot use " + mDatabase + " (" + cause + "): it runs the tests whose"
                + " dependencies it cannot read, and records nothing more in this JVM. Causes and remedies:"
                + " https://github.com/cyberyon-official/cocounit#database");
    }
}
