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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AccessMode;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.util.FileUtil;
import pro.cyberyon.cocounit.util.Types;

/**
 * Reads and writes a module's database.
 */
public final class Storer {

    private static final int LOCK_TIMEOUT_MS = 10000;

    /**
     * AUTO_SERVER: the JVM that holds the file serves the others.
     * COMPRESS: live pages as dense as compacted ones.
     */
    private static final String URL_SETTINGS = ";AUTO_SERVER=TRUE;TRACE_LEVEL_FILE=0;LOCK_TIMEOUT=" + LOCK_TIMEOUT_MS
            + ";NON_KEYWORDS=VALUE;MAX_COMPACT_TIME=0;COMPRESS=TRUE";

    /** H2 refuses it while another JVM holds the file. */
    private static final String READ_ONLY_SETTINGS = ";ACCESS_MODE_DATA=r;TRACE_LEVEL_FILE=0;NON_KEYWORDS=VALUE";

    private static final int LOCKED = 90020;

    /** H2 cannot initialize a file without data read-only. */
    private static final int READ_ONLY_WITHOUT_DATA = 90097;

    /**
     * Concurrent writes, lock takeover, lost serving JVM, compaction.
     * Also a file without data that a failed open left locked.
     */
    private static final List<Integer> RETRIED_ERROR_CODES = Arrays.asList(23505, 40001, 50200, 90131, 8000, LOCKED,
            90067, READ_ONLY_WITHOUT_DATA, 90098, 90121, 90135);

    private static final long RETRY_PAUSE_MS = 50;

    /** H2 refuses a longer array parameter. */
    private static final int MAX_ARRAY_LENGTH = 65536;

    /** Open without AUTO_SERVER, locked, lost serving JVM, or compacting. */
    private static final List<Integer> BUSY_ERROR_CODES = Arrays.asList(8000, LOCKED, 50200, 90067, 90098, 90121,
            90135);

    /** Path of cocounit-core in a Maven repository */
    private static final String CORE_REPOSITORY_PATH = "/pro/cyberyon/cocounit/cocounit-core/";

    /**
     * One statement: both halves read one database state.
     * A NULL checksum marks a dependency: id, test class.
     */
    private static final String SELECT_DEPENDENCIES = "WITH RECURSIVE Path(id, name) AS ("
            + " SELECT id, name FROM Segment WHERE parentId IS NULL UNION ALL"
            + " SELECT Segment.id, Path.name || '/' || Segment.name"
            + " FROM Path JOIN Segment ON Segment.parentId = Path.id)"
            + " SELECT Checksum.id, Path.name || '/' || File.name, Checksum.value FROM Checksum"
            + " JOIN File ON File.id = Checksum.fileId JOIN Path ON Path.id = File.segmentId"
            + " WHERE Checksum.id IN (SELECT Dependency.checksumId"
            + " FROM Test JOIN Dependency ON Dependency.testId = Test.id WHERE %1$s)"
            + " UNION ALL SELECT Dependency.checksumId, Test.className, NULL"
            + " FROM Test JOIN Dependency ON Dependency.testId = Test.id WHERE %1$s";

    /** A scan per table, then a read per index. Another column makes H2 skip the index. */
    private static final String SELECT_FULL_READS = "SELECT 'SELECT * FROM \"' || TABLE_NAME || '\" USE INDEX ()'"
            + " FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC' UNION ALL"
            + " SELECT 'SELECT ' || LISTAGG('\"' || COLUMN_NAME || '\"') || ' FROM \"' || TABLE_NAME"
            + " || '\" USE INDEX (\"' || INDEX_NAME || '\")' FROM INFORMATION_SCHEMA.INDEX_COLUMNS"
            + " WHERE TABLE_SCHEMA = 'PUBLIC' GROUP BY TABLE_NAME, INDEX_NAME";

    /**
     * H2 counts its sessions without reading them.
     * Their rows read other sessions' transactions unsynchronized.
     */
    private static final String COUNT_SESSIONS = "(SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS)";

    private static final String SELECT_TABLE = "SELECT 1 FROM INFORMATION_SCHEMA.TABLES"
            + " WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME = ?";

    /** schema.sql creates it last. */
    private static final String LAST_TABLE = "DEPENDENCY";

    /** Files of earlier versions lack it. */
    private static final String UNSAVED_TABLE = "UNSAVEDRECORD";

    private static final String DELETE_UNSAVED = "DELETE FROM UnsavedRecord WHERE className = ?";

    /** Only this session, and chunks filled below the bound. */
    private static final String SELECT_IS_SPARSE = "SELECT " + COUNT_SESSIONS + " = 1 AND (SELECT CAST(SETTING_VALUE"
            + " AS INT) FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME = 'info.CHUNKS_FILL_RATE') < %d";

    /** The last row change of this open, if this session is alone. */
    private static final String SELECT_OPENED = "SELECT CASE WHEN " + COUNT_SESSIONS + " = 1 THEN (SELECT"
            + " MAX(LAST_MODIFICATION) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC') END";

    private static final List<Callable<Void>> sHeld = new ArrayList<Callable<Void>>();

    /** Each goal has its own Storer: the warning is build-wide. */
    private static final Set<File> sWarned = new HashSet<File>();

    private static ClassLoader sDriverLoader;

    private final File mDatabase;

    private final File mLock;

    /** Symbolic root to the URL of its current directory */
    private final Map<String, String> mRoots = new LinkedHashMap<String, String>();

    /** The JVM's own: Surefire replaces System.err, mute after the last test. */
    private final PrintStream mErrors = System.err;

    private boolean mIsOff;

    private String mFirstCheckedClass;

    /**
     * By test class, then checksum id.
     * Null until a second test class is checked.
     */
    private Map<String, Map<String, RegData>> mClassDependencies;

    /**
     * Constructor; opens nothing.
     */
    public Storer(File rootDir) {
        File module = rootDir.getAbsoluteFile().getParentFile();
        this.mDatabase = new File(module, Names.DATABASE_FILE_NAME);
        this.mLock = new File(module, Names.DATABASE_NAME + ".lock.db");

        String core = Types.getResource(Storer.class).toExternalForm();
        int repositoryEnd = core.lastIndexOf(CORE_REPOSITORY_PATH);
        if (repositoryEnd != -1) {
            mRoots.put("repository:/", core.substring("jar:".length(), repositoryEnd + 1));
        }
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
        return selectDependencies("= ?2", className, methodName);
    }

    /**
     * Returns the dependencies of a test class whose selection is checked.
     */
    public synchronized Set<RegData> loadForCheck(String className) {
        if (mClassDependencies == null) {
            if (mFirstCheckedClass == null) {
                mFirstCheckedClass = className;
            }
            if (className.equals(mFirstCheckedClass)) {
                return load(className, "");
            }
            mClassDependencies = new HashMap<String, Map<String, RegData>>();
            for (String[] row : selectRows("Test.methodName = ''")) {
                mClassDependencies.computeIfAbsent(row[2], testClass -> new HashMap<String, RegData>())
                        .put(row[3], toRegData(row));
            }
        }
        Set<String> checksumIds = new HashSet<String>();
        for (String[] row : select("SELECT Dependency.checksumId FROM Test JOIN Dependency"
                + " ON Dependency.testId = Test.id WHERE Test.className = ? AND Test.methodName = ''", className)) {
            checksumIds.add(row[0]);
        }
        Map<String, RegData> dependencies = mClassDependencies.getOrDefault(className, Collections.emptyMap());
        if (!checksumIds.equals(dependencies.keySet())) {
            return load(className, "");
        }
        return new HashSet<RegData>(dependencies.values());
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
        delete("DELETE FROM Dependency WHERE testId IN"
                + " (SELECT id FROM Test WHERE className = ? AND methodName <> '')", className);
    }

    /**
     * Removes the unsaved record of a test class.
     */
    public synchronized void removeUnsaved(String className) {
        delete(DELETE_UNSAVED, className);
    }

    private void delete(String sql, String className) {
        // @Research(if statement).
        if (mIsOff || mDatabase.length() == 0 || !Config.X_DEPENDENCIES_SAVE_V) {
            return;
        }
        try {
            retry(() -> {
                try (Connection connection = open(false)) {
                    update(connection, sql, className);
                }
                return null;
            });
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
        }
    }

    /**
     * Replaces the dependencies that {@link #load} returns.
     */
    public synchronized void save(String className, String methodName, Set<RegData> regData) {
        save(className, Collections.singletonMap(methodName, regData));
    }

    /**
     * Replaces the dependencies of a test class and its methods, by method name, in one transaction.
     * An empty method name means the test class, whose unsaved record it removes.
     */
    public synchronized void save(String className, Map<String, Set<RegData>> dependencies) {
        // @Research(if statement).
        if (mIsOff || !Config.X_DEPENDENCIES_SAVE_V) {
            return;
        }
        try {
            retry(() -> {
                try (Connection connection = open(false)) {
                    begin(connection, UNSAVED_TABLE, LAST_TABLE);
                    // The class first: it inserts its methods' segments in order.
                    for (Map.Entry<String, Set<RegData>> test
                            : new TreeMap<String, Set<RegData>>(dependencies).entrySet()) {
                        String methodName = test.getKey();
                        update(connection, "MERGE INTO Test(className, methodName) KEY(className, methodName)"
                                + " VALUES (?, ?)", className, methodName);
                        int testId;
                        try (PreparedStatement select = connection.prepareStatement(
                                "SELECT id FROM Test WHERE className = ? AND methodName = ?")) {
                            testId = selectId(select, className, methodName);
                        }
                        update(connection, "DELETE FROM Dependency WHERE testId = ?", testId);
                        saveDependencies(connection, testId, test.getValue());
                    }
                    if (dependencies.containsKey("")) {
                        update(connection, DELETE_UNSAVED, className);
                    }
                    connection.commit();
                    // Its failure is the disk's: it warns like a failed save.
                    compactIfSparse(connection, 75);
                }
                return null;
            });
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
        }
    }

    /**
     * Returns the build of each unsaved record, by test class.
     */
    public synchronized Map<String, String> loadUnsavedBuilds() {
        Map<String, String> builds = new HashMap<String, String>();
        if (!select(SELECT_TABLE, UNSAVED_TABLE).isEmpty()) {
            for (String[] row : select("SELECT className, build FROM UnsavedRecord")) {
                builds.put(row[0], row[1]);
            }
        }
        return builds;
    }

    /**
     * Returns the test classes, after deleting a damaged database.
     * Compacts a file whose chunks are filled below 98%.
     * Otherwise reads it read-only, which leaves it unchanged.
     * A cause {@code findUnusable} finds turns the Storer off.
     * No test JVM may be running.
     */
    public synchronized List<String> loadTestClasses() {
        turnOffIfUnusable();
        finishLeftoverCompaction();
        SQLException damage = findDamage();
        if (damage != null) {
            if (mDatabase.delete()) {
                System.err.println("WARNING: Cocounit cannot read " + mDatabase + " (" + damage + "): it deletes it,"
                        + " runs every test and records their dependencies again.");
            } else {
                turnOff(new IOException("the file is damaged (" + damage + ") and cannot be deleted"));
            }
        }
        if (!mIsOff) {
            try {
                compactAtBuildStart();
            } catch (Exception | LinkageError ex) {
                turnOff(ex);
            }
        }
        return selectNames("SELECT className FROM Test WHERE methodName = '' ORDER BY className");
    }

    /**
     * Returns the dependencies of each test class, in one read.
     */
    public synchronized Map<String, Set<RegData>> loadClassDependencies() {
        Map<String, Set<RegData>> regData = new HashMap<String, Set<RegData>>();
        for (String[] row : selectRows("Test.methodName = ''")) {
            regData.computeIfAbsent(row[2], className -> new HashSet<RegData>()).add(toRegData(row));
        }
        return regData;
    }

    /**
     * Returns each stored path's test classes, data files included.
     */
    public synchronized Map<String, Set<String>> loadTestClassesByDependency() {
        turnOffIfUnusable();
        Map<String, Set<String>> testClasses = new HashMap<String, Set<String>>();
        for (String[] row : selectRows("Test.methodName = ''")) {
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
        try {
            retry(() -> {
                try (Connection connection = open(false)) {
                    begin(connection, UNSAVED_TABLE, LAST_TABLE);
                    update(connection, "MERGE INTO Test(className, methodName, failing)"
                            + " KEY(className, methodName) VALUES (?, '', ?)", className, isFailing ? 1 : 0);
                    connection.commit();
                }
                return null;
            });
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
        }
    }

    /** Stores the module's constants; returns the sorted names of those changed or removed. */
    public synchronized List<String> replaceConstants(Map<String, String> constants) {
        if (mIsOff || mDatabase.length() == 0 && constants.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return retry(() -> {
                Map<String, String> stored = new TreeMap<String, String>();
                boolean isLeftEmpty = false;
                try (Connection connection = open(false)) {
                    begin(connection, "CONSTANT", LAST_TABLE);
                    try (Statement statement = connection.createStatement();
                            ResultSet result = statement.executeQuery("SELECT name, value FROM Constant")) {
                        while (result.next()) {
                            stored.put(result.getString(1), result.getString(2));
                        }
                    }
                    // A write without a change would rewrite the held file.
                    if (!stored.equals(constants)) {
                        update(connection, "DELETE FROM Constant");
                        try (PreparedStatement insert = connection.prepareStatement(
                                "INSERT INTO Constant(name, value) VALUES (?, ?)")) {
                            for (Map.Entry<String, String> constant : constants.entrySet()) {
                                bind(insert, constant.getKey(), constant.getValue()).addBatch();
                            }
                            insert.executeBatch();
                        }
                        if (constants.isEmpty()) {
                            try (Statement statement = connection.createStatement();
                                    ResultSet test = statement.executeQuery("SELECT 1 FROM Test LIMIT 1")) {
                                isLeftEmpty = !test.next();
                            }
                        }
                        connection.commit();
                    }
                }
                // Kept, it would pass for a database without usable dependencies.
                if (isLeftEmpty && !isHeld()) {
                    mDatabase.delete();
                }
                stored.entrySet().removeAll(constants.entrySet());
                return new ArrayList<String>(stored.keySet());
            });
        } catch (Exception | LinkageError ex) {
            // Silent: the constants never change the selection, which warns itself.
            return Collections.emptyList();
        }
    }

    /** Whether constants are stored, and no test class was ever recorded. */
    public synchronized boolean holdsOnlyConstants() {
        // Opening a missing file would create it.
        if (mIsOff || mDatabase.length() == 0) {
            return false;
        }
        try (Connection connection = open(true);
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(
                        "SELECT EXISTS (SELECT 1 FROM Constant) AND NOT EXISTS (SELECT 1 FROM Test)")) {
            return result.next() && result.getBoolean(1);
        } catch (Exception | LinkageError ex) {
            // An older file has no table Constant.
            return false;
        }
    }

    /** Compacts a sparse file, copies it, then serves it until {@link #release}. */
    public void hold() {
        hold(null, Collections.<String>emptyList());
    }

    /**
     * Same as {@link #hold()}, and marks the record of each recorded test class as unsaved.
     * Leaves out the skipped ones (binary names) and those an earlier build marked.
     * A null build marks none.
     */
    public void hold(String build, Collection<String> skippedClasses) {
        File module = mDatabase.getParentFile();
        File copy = new File(module, Names.DATABASE_FILE_NAME + ".held");
        try {
            finishLeftoverCompaction();
            compactAtBuildStart();
            long length = mDatabase.length();
            FileTime modified = null;
            if (length > 0) {
                try {
                    FileTime beforeCopy = Files.getLastModifiedTime(mDatabase.toPath());
                    Files.copy(mDatabase.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    modified = beforeCopy;
                } catch (IOException ex) {
                    // On Windows, a JVM serving the file locks it.
                    copy.delete();
                }
            }
            Connection connection = open(false);
            String keptAt;
            try {
                int numOfMarked = 0;
                if (build == null) {
                    // Another table would change an earlier version's file.
                    begin(connection, LAST_TABLE);
                } else {
                    begin(connection, UNSAVED_TABLE, LAST_TABLE);
                    numOfMarked = markUnsaved(connection, build, skippedClasses);
                }
                connection.commit();
                if (length == 0) {
                    // A holder killed early would leave a file without tables.
                    update(connection, "CHECKPOINT");
                }
                String opened = selectOpened(connection);
                // A save since the copy moves the length or modification time.
                boolean isKept = numOfMarked == 0 && opened != null && modified != null
                        && mDatabase.length() == length
                        && modified.equals(Files.getLastModifiedTime(mDatabase.toPath()));
                keptAt = isKept ? opened : null;
            } catch (Exception ex) {
                connection.close();
                throw ex;
            }
            if (keptAt == null) {
                copy.delete();
            }
            synchronized (Storer.class) {
                sHeld.add(() -> {
                    try {
                        boolean isUnchanged;
                        try (Connection held = connection) {
                            isUnchanged = keptAt != null && keptAt.equals(selectOpened(held));
                            if (!isUnchanged) {
                                // H2's fill rate ignores commits not yet written.
                                held.createStatement().execute("CHECKPOINT SYNC");
                                // No test JVM runs: the build-start bound.
                                compactIfSparse(held, 98);
                            }
                        }
                        // H2 drops a refused rename of the compacted file.
                        finishLeftoverCompaction();
                        // H2 writes the lock file 25 ms before opening the file.
                        if (isUnchanged && !mLock.exists()) {
                            Files.move(copy.toPath(), mDatabase.toPath(), StandardCopyOption.REPLACE_EXISTING,
                                    StandardCopyOption.ATOMIC_MOVE);
                        }
                    } finally {
                        copy.delete();
                    }
                    return null;
                });
            }
        } catch (Exception | LinkageError ex) {
            copy.delete();
            // The selection or the test JVMs warn once on this cause.
        }
    }

    /** Whether a program holds the file: H2 locks it, others may refuse sharing. */
    public boolean isHeld() {
        if (!mDatabase.exists()) {
            return false;
        }
        // Not an H2 open: it also refuses beside a killed build's lock file.
        try (FileChannel channel = FileChannel.open(mDatabase.toPath(), StandardOpenOption.READ);
                FileLock lock = channel.tryLock(0, Long.MAX_VALUE, true)) {
            return lock == null;
        } catch (OverlappingFileLockException ex) {
            // This JVM holds it.
            return true;
        } catch (FileSystemException ex) {
            // A Windows sharing violation has no subclass; its message is localized.
            return !(ex instanceof AccessDeniedException);
        } catch (IOException ex) {
            return false;
        }
    }

    /** Restores each held file no session changed, else compacts it if sparse. */
    public static synchronized void release() {
        for (Callable<Void> held : sHeld) {
            try {
                held.call();
            } catch (Exception | LinkageError ex) {
                // The next build start compacts it.
            }
        }
        sHeld.clear();
        sWarned.clear();
    }

    // INTERNAL

    /** Ends a compaction a killed JVM or a refused rename left, from a read-only open. */
    private void finishLeftoverCompaction() {
        // Any H2 open deletes it; a writing open damages the file.
        File tempFile = new File(mDatabase.getPath() + ".tempFile");
        if (mIsOff || findUnusable() != null || !tempFile.exists() || isHeld()) {
            return;
        }
        try {
            Class.forName("org.h2.mvstore.MVStoreTool", true, getDriverLoader())
                    .getMethod("compact", String.class, String.class, boolean.class)
                    .invoke(null, mDatabase.getPath(), tempFile.getPath(), true);
            Files.move(tempFile.toPath(), mDatabase.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception | LinkageError ex) {
            // The next open deletes the temp file and meets the cause.
        }
    }

    private void compactAtBuildStart() throws Exception {
        // Pages written before COMPRESS: only a full compaction bounds them.
        // A just-compacted file reads 99: 98 skips it.
        if (mDatabase.length() > 0) {
            retry(() -> {
                boolean isReadSparse;
                try (Connection connection = open(true); Statement statement = connection.createStatement()) {
                    isReadSparse = isSparse(statement, 98);
                }
                if (isReadSparse) {
                    try (Connection connection = open(false)) {
                        compactIfSparse(connection, 98);
                    }
                }
                return null;
            });
        }
    }

    private static String selectOpened(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(SELECT_OPENED)) {
            return result.next() ? result.getString(1) : null;
        }
    }

    /** Creates the tables when one of these is missing. */
    private static void begin(Connection connection, String... tables) throws IOException, SQLException {
        connection.setAutoCommit(false);
        boolean isComplete = true;
        for (String table : tables) {
            try (PreparedStatement select = connection.prepareStatement(SELECT_TABLE);
                    ResultSet result = bind(select, table).executeQuery()) {
                isComplete &= result.next();
            }
        }
        // Even creating nothing makes H2 block readers until the commit.
        if (!isComplete) {
            byte[] schema = FileUtil.loadBytes(Storer.class.getResourceAsStream("schema.sql"));
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate(new String(schema, StandardCharsets.UTF_8));
            }
            connection.commit();
        }
    }

    private static int markUnsaved(Connection connection, String build, Collection<String> skippedClasses)
            throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO UnsavedRecord(className, build)"
                + " SELECT className, ? FROM Test WHERE methodName = ''"
                + " AND className NOT IN (SELECT className FROM UnsavedRecord)"
                + " AND className NOT IN (SELECT * FROM UNNEST(CAST(? AS VARCHAR ARRAY)))")) {
            return bind(insert, build, skippedClasses.toArray(new String[0])).executeUpdate();
        }
    }

    private void saveDependencies(Connection connection, int testId, Set<RegData> regData) throws SQLException {
        String[] directories = new String[regData.size()];
        String[] names = new String[directories.length];
        String[] kinds = new String[directories.length];
        String[] checksums = new String[directories.length];
        // Sorted sets: concurrent saves insert segments in one order.
        TreeMap<Integer, Set<String>> levels = new TreeMap<Integer, Set<String>>();
        int i = 0;
        for (RegData regDatum : regData) {
            String url = regDatum.getURLExternalForm();
            for (Map.Entry<String, String> root : mRoots.entrySet()) {
                url = url.replace(root.getValue(), root.getKey());
            }
            int slash = url.lastIndexOf('/');
            directories[i] = url.substring(0, slash);
            names[i] = url.substring(slash + 1);
            kinds[i] = names[i].endsWith(".class") ? "CLASS" : "DATA";
            checksums[i] = regDatum.getHash();
            String path = directories[i];
            int depth = path.length() - path.replace("/", "").length();
            while (levels.computeIfAbsent(depth, key -> new TreeSet<String>()).add(path) && depth > 0) {
                path = path.substring(0, path.lastIndexOf('/'));
                depth--;
            }
            i++;
        }
        Map<String, Integer> segmentIds = new HashMap<String, Integer>();
        // The level joins use =, which never matches a NULL parentId.
        try (PreparedStatement insertRoot = connection.prepareStatement(
                    "INSERT INTO Segment(parentId, name, kind) SELECT NULL, ?1, 'ROOT' WHERE NOT EXISTS"
                    + " (SELECT 1 FROM Segment WHERE parentId IS NULL AND name = ?1)");
                PreparedStatement selectRoot = connection.prepareStatement(
                    "SELECT id FROM Segment WHERE parentId IS NULL AND name = ?");
                PreparedStatement insertSegments = connection.prepareStatement(
                    "INSERT INTO Segment(parentId, name, kind)"
                    + " SELECT * FROM UNNEST(?, ?, ?) AS saved(parentId, name, kind) WHERE NOT EXISTS"
                    + " (SELECT 1 FROM Segment WHERE Segment.parentId = saved.parentId AND Segment.name = saved.name)");
                PreparedStatement selectSegments = connection.prepareStatement(
                    "SELECT saved.i, Segment.id FROM UNNEST(?, ?, ?) AS saved(i, parentId, name)"
                    + " JOIN Segment ON Segment.parentId = saved.parentId AND Segment.name = saved.name");
                PreparedStatement insertFile = connection.prepareStatement(
                    "INSERT INTO File(segmentId, name, kind)"
                    + " SELECT DISTINCT * FROM UNNEST(?, ?, ?) AS saved(segmentId, name, kind) WHERE NOT EXISTS"
                    + " (SELECT 1 FROM File WHERE File.segmentId = saved.segmentId AND File.name = saved.name)");
                PreparedStatement insertChecksum = connection.prepareStatement(
                    "INSERT INTO Checksum(fileId, value) SELECT DISTINCT File.id, saved.checksum"
                    + " FROM UNNEST(?, ?, ?) AS saved(segmentId, name, checksum)"
                    + " JOIN File ON File.segmentId = saved.segmentId AND File.name = saved.name WHERE NOT EXISTS"
                    + " (SELECT 1 FROM Checksum WHERE Checksum.fileId = File.id AND Checksum.value = saved.checksum)");
                PreparedStatement insertDependency = connection.prepareStatement(
                    "INSERT INTO Dependency(testId, checksumId) SELECT DISTINCT ?1, Checksum.id"
                    + " FROM UNNEST(?2, ?3, ?4) AS saved(segmentId, name, checksum)"
                    + " JOIN File ON File.segmentId = saved.segmentId AND File.name = saved.name"
                    + " JOIN Checksum ON Checksum.fileId = File.id AND Checksum.value = saved.checksum WHERE NOT EXISTS"
                    + " (SELECT 1 FROM Dependency WHERE testId = ?1 AND checksumId = Checksum.id)")) {
            for (String root : levels.getOrDefault(0, Collections.<String>emptySet())) {
                bind(insertRoot, root).executeUpdate();
                segmentIds.put(root, selectId(selectRoot, root));
            }
            for (Set<String> level : levels.tailMap(1).values()) {
                String[] paths = level.toArray(new String[0]);
                for (int from = 0; from < paths.length; from += MAX_ARRAY_LENGTH) {
                    int length = Math.min(paths.length - from, MAX_ARRAY_LENGTH);
                    Integer[] indexes = new Integer[length];
                    Integer[] parentIds = new Integer[length];
                    String[] segmentNames = new String[length];
                    String[] segmentKinds = new String[length];
                    for (int j = 0; j < length; j++) {
                        String path = paths[from + j];
                        int slash = path.lastIndexOf('/');
                        indexes[j] = from + j;
                        parentIds[j] = segmentIds.get(path.substring(0, slash));
                        segmentNames[j] = path.substring(slash + 1);
                        segmentKinds[j] = segmentNames[j].endsWith("!") ? "ARCHIVE" : "DIRECTORY";
                    }
                    bind(insertSegments, parentIds, segmentNames, segmentKinds).executeUpdate();
                    try (ResultSet result = bind(selectSegments, indexes, parentIds, segmentNames).executeQuery()) {
                        while (result.next()) {
                            segmentIds.put(paths[result.getInt(1)], result.getInt(2));
                        }
                    }
                }
            }
            Integer[] fileSegmentIds = new Integer[directories.length];
            for (int j = 0; j < directories.length; j++) {
                fileSegmentIds[j] = segmentIds.get(directories[j]);
            }
            // Each statement of a slice is one round trip to a holding JVM.
            for (int from = 0; from < names.length; from += MAX_ARRAY_LENGTH) {
                int to = Math.min(names.length, from + MAX_ARRAY_LENGTH);
                Integer[] sliceSegmentIds = Arrays.copyOfRange(fileSegmentIds, from, to);
                String[] sliceNames = Arrays.copyOfRange(names, from, to);
                String[] sliceChecksums = Arrays.copyOfRange(checksums, from, to);
                bind(insertFile, sliceSegmentIds, sliceNames, Arrays.copyOfRange(kinds, from, to)).executeUpdate();
                bind(insertChecksum, sliceSegmentIds, sliceNames, sliceChecksums).executeUpdate();
                bind(insertDependency, testId, sliceSegmentIds, sliceNames, sliceChecksums).executeUpdate();
            }
        }
    }

    /** Each save leaves dead chunks: the file would grow eightfold. */
    private static void compactIfSparse(Connection connection, int fillRateBound) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (!isSparse(statement, fillRateBound)) {
                return;
            }
            // New sessions now wait; the re-check sees one opened meanwhile.
            // Closing the connection ends the exclusive mode.
            statement.execute("SET EXCLUSIVE 1");
            if (isSparse(statement, fillRateBound)) {
                statement.execute("SHUTDOWN COMPACT");
            }
        }
    }

    private static boolean isSparse(Statement statement, int fillRateBound) throws SQLException {
        try (ResultSet result = statement.executeQuery(String.format(Locale.ROOT, SELECT_IS_SPARSE, fillRateBound))) {
            return result.next() && result.getBoolean(1);
        }
    }

    /** Reads every table and index row; returns the error, or null. */
    private SQLException findDamage() {
        if (mIsOff || mDatabase.length() == 0) {
            return null;
        }
        try (Connection connection = open(true); Statement statement = connection.createStatement()) {
            // H2 opens a file without a readable chunk as empty.
            // schema.sql creates Dependency last.
            statement.executeQuery("SELECT 1 FROM Dependency WHERE FALSE").close();
            List<String> reads = new ArrayList<String>();
            try (ResultSet result = statement.executeQuery(SELECT_FULL_READS)) {
                while (result.next()) {
                    reads.add(result.getString(1));
                }
            }
            for (String read : reads) {
                try (ResultSet result = statement.executeQuery(read)) {
                    while (result.next()) {
                        // Each row reaches the page that holds it.
                    }
                }
            }
            return null;
        } catch (Exception | LinkageError ex) {
            if (ex instanceof SQLException && ((SQLException) ex).getErrorCode() == READ_ONLY_WITHOUT_DATA) {
                // H2's message blames a read-only file.
                return new SQLException("the file holds no readable data", ex);
            }
            if (ex instanceof SQLException && !BUSY_ERROR_CODES.contains(((SQLException) ex).getErrorCode())) {
                return (SQLException) ex;
            }
            turnOff(ex);
            return null;
        }
    }

    private Set<RegData> selectDependencies(String methodCondition, String... parameters) {
        Set<RegData> regData = new HashSet<RegData>();
        for (String[] row : selectRows("Test.className = ?1 AND Test.methodName " + methodCondition, parameters)) {
            regData.add(toRegData(row));
        }
        return regData;
    }

    /** Returns the path, checksum, test class and checksum id of each dependency. */
    private List<String[]> selectRows(String condition, String... parameters) {
        List<String[]> selected = select(String.format(Locale.ROOT, SELECT_DEPENDENCIES, condition), parameters);
        Map<String, String[]> checksums = new HashMap<String, String[]>();
        for (String[] row : selected) {
            if (row[2] != null) {
                checksums.put(row[0], row);
            }
        }
        List<String[]> rows = new ArrayList<String[]>();
        for (String[] row : selected) {
            if (row[2] == null) {
                String[] checksum = checksums.get(row[0]);
                if (checksum == null) {
                    turnOff(new IOException("a dependency of " + row[1] + " has no checksum"));
                    return Collections.emptyList();
                }
                rows.add(new String[] { checksum[1], checksum[2], row[1], checksum[0] });
            }
        }
        return rows;
    }

    private RegData toRegData(String[] row) {
        String url = row[0];
        for (Map.Entry<String, String> root : mRoots.entrySet()) {
            url = url.replace(root.getKey(), root.getValue());
        }
        return new RegData(url, row[1]);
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
        try {
            return retry(() -> {
                List<String[]> rows = new ArrayList<String[]>();
                try (Connection connection = open(true);
                        PreparedStatement statement = connection.prepareStatement(sql);
                        ResultSet result = bind(statement, (Object[]) parameters).executeQuery()) {
                    int numOfColumns = result.getMetaData().getColumnCount();
                    while (result.next()) {
                        String[] row = new String[numOfColumns];
                        for (int i = 0; i < numOfColumns; i++) {
                            row[i] = result.getString(i + 1);
                        }
                        rows.add(row);
                    }
                }
                return rows;
            });
        } catch (Exception | LinkageError ex) {
            turnOff(ex);
            // Some dependencies without the others would skip affected tests.
            return Collections.emptyList();
        }
    }

    /** Replays a transaction while another JVM writes or serves. */
    private static <T> T retry(Callable<T> transaction) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(3 * LOCK_TIMEOUT_MS);
        while (true) {
            try {
                return transaction.call();
            } catch (SQLException ex) {
                if (!RETRIED_ERROR_CODES.contains(ex.getErrorCode()) || System.nanoTime() > deadline) {
                    throw ex;
                }
                try {
                    Thread.sleep(RETRY_PAUSE_MS);
                } catch (InterruptedException interrupt) {
                    Thread.currentThread().interrupt();
                    throw interrupt;
                }
            }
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
    private Connection open(boolean readOnly) throws Exception {
        IOException unusable = findUnusable();
        if (unusable != null) {
            // Silent: the selection warned once for the build.
            mIsOff = true;
            throw unusable;
        }
        if (isHeld()) {
            // Skips H2's failed open of the file before it joins the server.
            try {
                Properties lock = new Properties();
                lock.load(new ByteArrayInputStream(Files.readAllBytes(mLock.toPath())));
                String server = lock.getProperty("server");
                String id = lock.getProperty("id");
                if (server != null && id != null) {
                    return connect("tcp://" + server + "/" + id + URL_SETTINGS);
                }
            } catch (IOException | SQLException ex) {
                // A dead or foreign server: H2's own open finds the holder.
            }
        }
        mDatabase.getParentFile().mkdirs();
        String file = "file:" + new File(mDatabase.getParentFile(), Names.DATABASE_NAME);
        if (readOnly) {
            try {
                return connect(file + READ_ONLY_SETTINGS);
            } catch (SQLException ex) {
                // Another JVM holds the file: read through it.
                try {
                    return connect(file + URL_SETTINGS);
                } catch (SQLException second) {
                    // H2's failed open can leave the file locked.
                    throw second.getErrorCode() == LOCKED && ex.getErrorCode() != LOCKED ? ex : second;
                }
            }
        }
        return connect(file + URL_SETTINGS);
    }

    /** Opens the URL after {@code jdbc:h2:}. */
    private Connection connect(String url) throws Exception {
        try {
            return (Connection) Class.forName("org.h2.jdbc.JdbcConnection", true, getDriverLoader())
                    .getConstructor(String.class, Properties.class, String.class, Object.class, boolean.class)
                    .newInstance("jdbc:h2:" + url, new Properties(), "", "", false);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Exception) {
                throw (Exception) ex.getCause();
            }
            throw new SQLException(ex.getCause());
        }
    }

    private static synchronized ClassLoader getDriverLoader() throws MalformedURLException, ClassNotFoundException {
        if (sDriverLoader == null) {
            ClassLoader loader = new URLClassLoader(new URL[] { new URL(Types.getResource(Storer.class), "../h2/") },
                    Driver.class.getClassLoader());
            // H2 reads it once: the server listens on loopback only.
            String bindAddress = System.getProperty("h2.bindAddress");
            System.setProperty("h2.bindAddress", "127.0.0.1");
            try {
                Class.forName("org.h2.engine.SysProperties", true, loader);
            } finally {
                if (bindAddress == null) {
                    System.clearProperty("h2.bindAddress");
                } else {
                    System.setProperty("h2.bindAddress", bindAddress);
                }
            }
            sDriverLoader = loader;
        }
        return sDriverLoader;
    }

    /**
     * H2 fails on a directory at the path, an unreadable or read-only file,
     * a directory refusing new files, or an unreadable lock file.
     */
    private IOException findUnusable() {
        if (mDatabase.isDirectory()) {
            return new IOException("a directory is at its path");
        }
        // Only NOFOLLOW_LINKS sees a link that leads nowhere.
        if (Files.exists(mDatabase.toPath(), LinkOption.NOFOLLOW_LINKS) && !Files.isReadable(mDatabase.toPath())) {
            return new IOException("the file cannot be read");
        }
        // isWritable sees permission entries; it is false on missing files.
        if (mDatabase.exists() && !Files.isWritable(mDatabase.toPath())) {
            return new IOException("the file is read-only");
        }
        // A missing directory is no cause: open() creates it.
        File module = mDatabase.getParentFile();
        if (module.isDirectory() && !Files.isWritable(module.toPath())) {
            return new IOException("its directory refuses new files");
        }
        // Another JVM may delete the lock between two checks.
        try {
            mLock.toPath().getFileSystem().provider().checkAccess(mLock.toPath(), AccessMode.READ);
            return null;
        } catch (NoSuchFileException ex) {
            return null;
        } catch (IOException ex) {
            // Windows refuses even the attributes of a file deleted while still open; a denied read keeps them.
            try {
                Files.readAttributes(mLock.toPath(), BasicFileAttributes.class);
                return new IOException("its lock file cannot be read");
            } catch (IOException deleting) {
                return null;
            }
        }
    }

    /** Whether the file is missing, or empty and usable; opens nothing. */
    public boolean isEmpty() {
        return mDatabase.length() == 0 && findUnusable() == null;
    }

    /** Whether this Storer turned itself off, warned or silent. */
    public synchronized boolean isOff() {
        return mIsOff;
    }

    /** Warns once on a cause {@code findUnusable} finds, then loads and records nothing. */
    public void turnOffIfUnusable() {
        IOException unusable = findUnusable();
        if (unusable != null) {
            turnOff(unusable);
        }
    }

    private void turnOff(Throwable cause) {
        if (mIsOff) {
            return;
        }
        mIsOff = true;
        synchronized (Storer.class) {
            if (!sWarned.add(mDatabase)) {
                return;
            }
        }
        String warning = "WARNING: Cocounit cannot use " + mDatabase + " (" + cause + "): it runs the tests whose"
                + " dependencies it cannot read, and records nothing more in this JVM. Causes and remedies:"
                + " https://github.com/cyberyon-official/cocounit#database";
        if (Config.DEFERRED_RECORDING_V) {
            // Surefire stops reading this stream at a byte its charset refuses.
            mErrors.println(warning.replaceAll("[^\\p{ASCII}]", "?"));
        } else {
            System.err.println(warning);
        }
    }
}
