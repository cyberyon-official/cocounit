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
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeSet;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.hash.Hasher;
import pro.cyberyon.cocounit.io.FileRecorder;
import pro.cyberyon.cocounit.log.Log;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import pro.cyberyon.cocounit.research.Research;

/**
 * Analyzes regression data to check if resource has been modified.
 */
public final class DependencyAnalyzer {

    /** Suffix of a test class in the run log */
    private static final String CLASS_EXT = "clz";

    /** Suffix of an arbitrary run in the run log */
    private static final String COV_EXT = "cov";

    /** Cache of test->run mappings; useful if there are Parameterized tests (note that we limit the size) */
    private final Map<String, Boolean> mFullTestName2Rerun;

    /** IO Storer */
    private final Storer mStorer;

    /** Hasher */
    private final Hasher mHasher;

    /** root.dir */
    private final String mRootDir;
    
    /** dependencies.append */
    private final boolean mDependenciesAppend;

    /**
     * Constructor.
     */
    public DependencyAnalyzer(Hasher hasher, Storer storer) {
        this.mStorer = storer;
        this.mHasher = hasher;

        this.mRootDir = Config.ROOT_DIR_V;
        this.mDependenciesAppend = Config.DEPENDENCIES_APPEND_V;

        this.mFullTestName2Rerun = new HashMap<String, Boolean>();
    }

    public synchronized void beginCoverage(String name) {
        beginCoverage(name, COV_EXT, false);
    }
    
    public synchronized void endCoverage(String name) {
        endCoverage(name, true);
    }

    public synchronized boolean isAffected(String name) {
        String fullMethodName = name + "." + COV_EXT;
        Set<RegData> regData = mStorer.load(name, "");
        boolean isAffected = isAffected(regData);
        recordTestAffectedOutcome(fullMethodName, isAffected);
        return isAffected;
    }

    /**
     * This method should be invoked to indicate that coverage measurement
     * should start. In JUnit it is expected that this method will be invoked to
     * measure coverage for a test class.
     * 
     * @param className
     *            Tag used to identify this coverage measure.
     */
    public synchronized void beginClassCoverage(String className) {
        beginClassCoverage(className, true);
    }

    /**
     * Same as {@link #beginClassCoverage(String)}, but the dependencies
     * collected so far are kept (not cleaned) if isCleanCollected is
     * false; used when several test classes run concurrently, in which
     * case each class gets all dependencies collected in the JVM.
     */
    public synchronized void beginClassCoverage(String className, boolean isCleanCollected) {
        if (isOnMustRunList(className)) {
            return;
        }
        // Note that we do not record affected outcome is already recorded
        // when checked if class is affected.
        beginCoverage(className, CLASS_EXT, false, isCleanCollected);
    }

    /**
     * This method should be invoked to indicated that coverage measurement
     * should end. In JUnit it is expected that this method will be invoked to
     * measure coverage for a test class.
     * 
     * @param className
     *            Tag used to identify this coverage measure.
     */
    public synchronized void endClassCoverage(String className) {
        endClassCoverage(className, true);
    }

    /**
     * Same as {@link #endClassCoverage(String)}, but the collected
     * dependencies are kept (not cleaned) after they are saved if
     * isCleanCollected is false.
     */
    public synchronized void endClassCoverage(String className, boolean isCleanCollected) {
        if (isOnMustRunList(className)) {
            return;
        }
        endCoverage(className, isCleanCollected);
    }
    
    /**
     * Checks if class is affected since the last run.
     * 
     * @param className
     *            Name of the class.
     * @return True if class if affected, false otherwise.
     * 
     * TODO: this method and starting coverage do some duplicate work
     */
    public synchronized boolean isClassAffected(String className) {
        if (isOnMustRunList(className)) {
            return true;
        }
        boolean isAffected = true;
        String fullMethodName = className + "." + CLASS_EXT;
        Set<RegData> regData = mStorer.load(className, "");
        isAffected = isAffected(regData);
        recordTestAffectedOutcome(fullMethodName, isAffected);
        return isAffected;
    }

    // TEST (METHOD) LEVEL; used for JUnit 5 method-level selection.

    /**
     * Saves the given dependencies (URLs) of the given test.
     * Recorded ones that are now missing stay.
     */
    public synchronized void saveTestDependencies(String className, String testName, String[] externalForms) {
        Map<String, String> hashes = mHasher.hashExternalForms(externalForms);
        // A run without the class cannot record it.
        // Keep it: its return affects the test.
        String[] earlier = extractExternalForms(mStorer.load(className, testName));
        for (Entry<String, String> entry : mHasher.hashExternalForms(earlier).entrySet()) {
            if (entry.getValue().startsWith(Hasher.MISSING)) {
                hashes.put(entry.getKey(), entry.getValue());
            }
        }
        Set<RegData> regData = new TreeSet<RegData>(new RegData.RegComparator());
        for (Entry<String, String> entry : hashes.entrySet()) {
            regData.add(new RegData(entry.getKey(), entry.getValue()));
        }
        mStorer.save(className, testName, regData);
    }

    /**
     * Returns true if the given test is affected, i.e., its
     * dependencies are not known or any of them changed.
     */
    public synchronized boolean isTestAffected(String className, String testName) {
        return isAffected(mStorer.load(className, testName));
    }

    /**
     * Returns the URLs of the dependencies of all tests of the given
     * class (for which dependencies were saved).
     */
    public synchronized String[] loadTestDependencyURLs(String className) {
        return extractExternalForms(mStorer.loadMethodDependencies(className));
    }

    /**
     * Removes the dependencies of all tests of the given class.
     */
    public synchronized void removeTestDependencies(String className) {
        mStorer.removeMethodDependencies(className);
    }

    /**
     * Returns true if test is affected. Test is affected if hash of any
     * resource does not match old hash.
     */
    public synchronized boolean isAffected(Set<RegData> regData) {
        return regData == null || regData.size() == 0 || hasHashChanged(regData);
    }

    /**
     * Describes the checksums the checks of this analyzer computed.
     */
    public String describeChecksums() {
        return mHasher.describeChecksums();
    }

    // INTERNAL

    /**
     * We identify cases that are currently (almost) impossible to
     * support purely from Java.
     *
     * org.apache.log4j.net.SocketServerTestCase (from Log4j project)
     * test is run/specified in build.xml.  The test runs a Java
     * process and test in parallel (two VMs).  In addition Java
     * process takes as input the number of tests that would be
     * executed.  Of course this would fail in the first place because
     * of the number of tests.  However, that is not the only problem;
     * Java process is a server that waits for connection, so if no
     * test is executed this process would just be alive forever.
     * See http://svn.apache.org/repos/asf/logging/log4j/trunk
     * (revision 1344108) and file tests/build.xml for details.
     */
    @Research
    private boolean isOnMustRunList(String className) {
        return className.equals("org.apache.log4j.net.SocketServerTestCase");
    }

    private boolean beginCoverage(String className, String methodName, boolean isRecordAffectedOutcome) {
        return beginCoverage(className, methodName, isRecordAffectedOutcome, true);
    }

    private boolean beginCoverage(String className, String methodName, boolean isRecordAffectedOutcome,
            boolean isCleanCollected) {
        // Fully qualified method name.
        String fullMethodName = className + "." + methodName;

        // Clean previously collected coverage.
        if (isCleanCollected) {
            CoverageMonitor.clean();
        }

        if (!Config.DEPENDENCIES_NIO_V.isEmpty() && !(System.getSecurityManager() instanceof FileRecorder)) {
            System.err.println("ERROR: Cocounit cannot record the files that tests read (parameter tracking):"
                    + " its SecurityManager is not installed in this JVM, or a test replaced it."
                    + " On Java 18 to 23, add -Djava.security.manager=allow to the test JVM (Surefire argLine)."
                    + " From Java 24, remove tracking (and dependencies.nio in xargs)."
                    + " A test that replaces the SecurityManager must restore it.");
            System.exit(1);
        }

        // Check if test has been seen; this can happen when a test is in
        // Parameterized class or if the same test is invoked twice (which is
        // present in some projects: as part of a test suite and separate).
        // We force the execution as the execution may differ and we union
        // the coverage (load the old one and new one will be appended).
        if (mFullTestName2Rerun.containsKey(fullMethodName)) {
            Set<RegData> regData = mStorer.load(className, "");
            CoverageMonitor.addURLs(extractExternalForms(regData));
            return mFullTestName2Rerun.get(fullMethodName);
        }

        Set<RegData> regData = mStorer.load(className, "");
        boolean isAffected = isAffected(regData);
        if (isRecordAffectedOutcome) {
            recordTestAffectedOutcome(fullMethodName, isAffected);
        }

        // If in append mode add urls; we used this append mode when we noticed that
        // some runs give non-deterministic coverage, so we wanted to run the same
        // test several times and do union of coverage.
        if (mDependenciesAppend) {
            CoverageMonitor.addURLs(extractExternalForms(regData));
            // Force run
            isAffected = true;
        }

        // Collect tests that have been affected.
        mFullTestName2Rerun.put(fullMethodName, isAffected);
        
        return isAffected;
    }
    
    private String[] extractExternalForms(Set<RegData> regData) {
        String[] externalForms = new String[regData.size()];
        int i = 0;
        for (RegData el : regData) {
            externalForms[i] = el.getURLExternalForm();
            i++;
        }
        return externalForms;
    }
    
    private void endCoverage(String className, boolean isCleanCollected) {
        saveTestDependencies(className, "", CoverageMonitor.getURLs());
        // Clean monitor after the test finished the execution
        if (isCleanCollected) {
            CoverageMonitor.clean();
        }
    }

    /**
     * Hashes files and compares with the old hashes. If any hash is different,
     * returns true; false otherwise.
     */
    private boolean hasHashChanged(Set<RegData> regData) {
        try {
            for (RegData el : regData) {
                if (!mHasher.hashURL(el.getURLExternalForm()).equals(el.getHash())) {
                    Log.d("CHANGED", el.getURLExternalForm());
                    return true;
                }
            }
            return false;
        } finally {
            mHasher.closeJars();
        }
    }

    @Research
    private void recordTestAffectedOutcome(String fullMethodName, boolean isAffected) {
        if (!Config.X_LOG_RUNS_V) {
            return;
        }
        try {
            File f = new File(Config.RUN_INFO_V);
            f.getParentFile().mkdirs();
            PrintWriter pw = new PrintWriter(new FileOutputStream(f, true));
            pw.println(mRootDir + "." + fullMethodName + " " + (isAffected ? "RUN" : "SKIP"));
            pw.close();
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }
}
