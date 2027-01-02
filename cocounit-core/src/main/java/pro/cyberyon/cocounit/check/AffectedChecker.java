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

package pro.cyberyon.cocounit.check;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.data.DependencyAnalyzer;
import pro.cyberyon.cocounit.data.RegData;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.hash.Hasher;

/**
 * Finds the test classes that are not affected.
 */
public class AffectedChecker {

    /** Print non affected classes in ant mode */
    private static final String ANT_MODE = "--ant";

    /** Print non affected classes in maven mode enclosed in <excludes> */
    private static final String MAVEN_MODE = "--mvn";

    /** Print non affected classes in maven mode without surrounding <excludes> */
    private static final String MAVEN_SIMPLE_MODE = "--mvn-simple";

    /** Print (non) affected classes in debug mode */
    private static final String DEBUG_MODE = "--debug";

    /**
     * The user has to specify directory that keep coverage and optionally
     * mode that should be used to print non affected classes.
     */
    public static void main(String[] args) {
        // Parse arguments.
        String coverageDirName = null;
        if (args.length == 0) {
            System.out.println("Incorrect arguments.  Directory with coverage has to be specified.");
            System.exit(1);
        }
        coverageDirName = args[0];
        String mode = null;
        if (args.length > 1) {
            mode = args[1];
        }
        // args[2] (--force-cache-use) is accepted, but the cache is always used.

        Set<String> allClasses = new HashSet<String>();
        Set<String> affectedClasses = new HashSet<String>();
        Properties options = Config.unpackOptions(args.length > 3 ? args[3] : null);

        List<String> nonAffectedClasses = findNonAffectedClasses(new File(coverageDirName), options, allClasses,
                affectedClasses, null, UnaryOperator.identity(), line -> { });

        // Print non affected classes.
        printNonAffectedClasses(allClasses, affectedClasses, nonAffectedClasses, mode);
    }

    /**
     * Finds the list of non-affected test classes. This method is intented to
     * be invoked from build plugins/tasks.
     * 
     * @param workingDirectory
     *            Directory that a relative root.dir starts from
     * @param options
     *            Cocounit options
     * @return List of non-affected test classes.
     */
    public static List<String> findNonAffectedClasses(File workingDirectory, String options) {
        return findNonAffectedClasses(workingDirectory, options, new HashSet<String>(), null,
                UnaryOperator.identity(), line -> { });
    }

    /**
     * Finds the list of non-affected test classes, and the affected
     * ones (e.g., to report the selection). This method is intended to
     * be invoked from build plugins/tasks.
     *
     * @param workingDirectory
     *            Directory that a relative root.dir starts from
     * @param options
     *            Cocounit options
     * @param affectedClasses
     *            Receives the (binary) names of the affected test
     *            classes that have collected dependencies
     * @param classPath
     *            Gives the classes of the test run. If null,
     *            only the content of recorded files counts.
     * @param urlToRead
     *            Maps a recorded URL to the URL to checksum now
     * @param debugLog
     *            Receives the count and time of the computed checksums
     * @return List of non-affected test classes (in the format of the
     *         excludes of Ant and Maven, e.g., p/ATest.java).
     */
    public static List<String> findNonAffectedClasses(File workingDirectory, String options,
            Set<String> affectedClasses, ClassLoader classPath, UnaryOperator<String> urlToRead,
            Consumer<String> debugLog) {
        Properties props = Config.unpackOptions(options);
        return formatNonAffectedClassesForAntAndMaven(findNonAffectedClasses(loadRootDir(workingDirectory, props),
                props, new HashSet<String>(), affectedClasses, classPath, urlToRead, debugLog));
    }

    /**
     * Finds the list of test classes that had at least one failing test method
     * last time when they were run. This method is intended to be invoked from
     * build plugins/tasks.
     * 
     * @param workingDirectory
     *            Directory that a relative root.dir starts from
     * @param options
     *            Cocounit options
     * @return List of test classes that had at least one failing test in the
     *         latest run
     */
    public static List<String> findRecentlyFailingClasses(File workingDirectory, String options) {
        Storer storer = new Storer(loadRootDir(workingDirectory, Config.unpackOptions(options)));
        return formatNonAffectedClassesForAntAndMaven(storer.loadFailingClasses());
    }

    // INTERNAL

    private static File loadRootDir(File workingDirectory, Properties options) {
        String path = Config.getURIString(options, Config.ROOT_DIR_N, Names.COCOUNIT_ROOT_DIR_NAME);
        File rootDir = new File(path);
        return rootDir.isAbsolute() ? rootDir : new File(workingDirectory, path);
    }

    private static List<String> formatNonAffectedClassesForAntAndMaven(List<String> nonAffectedClasses) {
        List<String> formatted = new ArrayList<String>();
        for (String binClassName : nonAffectedClasses) {
            formatted.add(binClassName.replaceAll("\\.", "/") + ".java");
        }
        return formatted;
    }

    private static List<String> findNonAffectedClasses(File rootDir, Properties options, Set<String> allClasses,
            Set<String> affectedClasses, ClassLoader classPath, UnaryOperator<String> urlToRead,
            Consumer<String> debugLog) {
        Storer storer = new Storer(rootDir);
        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(options, classPath), storer);

        // A read-write fallback writes a chunk: one read for all classes.
        List<String> testClasses = storer.loadTestClasses();
        // A failed read leaves the dependencies below empty: all tests run.
        Map<String, String> unsavedBuilds = storer.loadUnsavedBuilds();
        String build = options.getProperty(Config.BUILD_N, "");
        Map<String, Set<RegData>> dependencies = storer.loadClassDependencies();
        for (String className : testClasses) {
            allClasses.add(className);
            Set<RegData> toRead = new HashSet<RegData>();
            for (RegData recorded : dependencies.getOrDefault(className, Collections.emptySet())) {
                String checksum = classPath != null ? recorded.getHash()
                        : recorded.getHash().replace(Hasher.ELSEWHERE, "").replace(Hasher.MISSING, "");
                toRead.add(new RegData(urlToRead.apply(recorded.getURLExternalForm()), checksum));
            }
            if (!unsavedBuilds.getOrDefault(className, build).equals(build) || analyzer.isAffected(toRead)) {
                affectedClasses.add(className);
            }
        }
        debugLog.accept("Maven-side selection, " + analyzer.describeChecksums());

        // Find test classes that are not affected.
        List<String> nonAffectedClasses = new ArrayList<String>(new HashSet<String>(allClasses));
        nonAffectedClasses.removeAll(affectedClasses);
        Collections.sort(nonAffectedClasses);
        return nonAffectedClasses;
    }

    /**
     * Prints non affected classes in the given mode. If mode is not specified,
     * one class is printed per line.
     */
    private static void printNonAffectedClasses(Set<String> allClasses, Set<String> affectedClasses,
            List<String> nonAffectedClasses, String mode) {
        if (mode != null && mode.equals(ANT_MODE)) {
            StringBuilder sb = new StringBuilder();
            for (String className : nonAffectedClasses) {
                className = className.replaceAll("\\.", "/");
                sb.append("<exclude name=\"" + className + ".java\"/>");
            }
            System.out.println(sb);
        } else if (mode != null && mode.equals(MAVEN_SIMPLE_MODE)) {
            StringBuilder sb = new StringBuilder();
            for (String className : nonAffectedClasses) {
                className = className.replaceAll("\\.", "/");
                sb.append("<exclude>");
                sb.append(className).append(".java");
                sb.append("</exclude>");
            }
            System.out.println(sb);
        } else if (mode != null && mode.equals(MAVEN_MODE)) {
            StringBuilder sb = new StringBuilder();
            sb.append("<excludes>");
            for (String className : nonAffectedClasses) {
                className = className.replaceAll("\\.", "/");
                sb.append("<exclude>");
                sb.append(className).append(".java");
                sb.append("</exclude>");
            }
            sb.append("</excludes>");
            System.out.println(sb);
        } else if (mode != null && mode.equals(DEBUG_MODE)) {
            System.out.println("AFFECTED: " + affectedClasses);
            System.out.println("NONAFFECTED: " + nonAffectedClasses);
        } else {
            for (String className : nonAffectedClasses) {
                System.out.println(className);
            }
        }
    }
}
