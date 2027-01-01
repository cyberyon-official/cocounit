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

package pro.cyberyon.cocounit;

import java.lang.instrument.Instrumentation;
import java.lang.instrument.UnmodifiableClassException;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import pro.cyberyon.cocounit.agent.CocounitAgent;
import pro.cyberyon.cocounit.data.DeferredRecorder;
import pro.cyberyon.cocounit.data.DependencyAnalyzer;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.dynamic.DynamicCocounit;
import pro.cyberyon.cocounit.hash.Hasher;
import pro.cyberyon.cocounit.log.Log;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import pro.cyberyon.cocounit.research.Research;

/**
 * Tool Facade/Singleton. This class should be the only interaction between other
 * code (e.g., JUnit) and Tool. This class should be notified when the recording
 * (of coverage) should start and when the recording should stop; everything
 * else (e.g., instrumentation, hashing, etc.) should be initiated by this class
 * (or from other classes invoked by this class).
 * 
 * Note that access using this class may access monitors that can be access by
 * other threads at the same time.
 */
public final class Cocounit {

    /** The only instance of this class */
    private static Cocounit inst;

    /** Regression data analyzer */
    private DependencyAnalyzer mDependencyAnalyzer;

    /** Database of the module */
    private Storer mStorer;
    
    /** Checksums of the test threads */
    private Hasher mHasher;

    /** Saves the records in the background; null when they are not deferred */
    private DeferredRecorder mRecorder;

    /** The background thread's own: the next test class waits for no lock */
    private Hasher mBackgroundHasher;
    private Storer mBackgroundStorer;
    private DependencyAnalyzer mBackgroundAnalyzer;

    /** Flag to indicate if Tool (this factory) is enabled */
    private final boolean mIsEnabled;

    /** Ensures that one test is running at a time in this VM */
    private final ReentrantLock mTestLock;
    
    /** Enable/disable run of all tests */
    private final boolean mIsForceall;

    /** Enable/disable run of failing tests */
    private final boolean mIsForcefailing;

    /**
     * Constructor.
     */
    private Cocounit() {
        this.mIsEnabled = initAndReportSuccess();
        Log.d("Tool enabled for this run/VM: " + mIsEnabled);
        this.mTestLock = new ReentrantLock();
        this.mIsForceall = Config.FORCE_ALL_V;
        this.mIsForcefailing = Config.FORCE_FAILING_V;
        if (mIsEnabled && !mIsForceall && Config.DEBUG_V) {
            // Log writes to the native stderr, which Surefire still prints then.
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> Log.d("Test-JVM selection,", mDependencyAnalyzer.describeChecksums())));
        }
    }
    
    /**
     * Returns the only instance of this class. This method will construct
     * and initialize the instance if it was not previously constructed.
     */
    public static Cocounit inst() {
        if (inst != null) return inst;
        synchronized (Cocounit.class) {
            if (inst == null) {
                inst = new Cocounit();
            }
        }
        return inst;
    }

    // RUNTIME ACCESS

    public boolean checkIfAffected(String name) {
        Log.d("Checking if affected:", name);
        return mIsEnabled ? mDependencyAnalyzer.isAffected(name) : true;
    }

    public void startCollectingDependencies(String name) {
        Log.d("Begin collecting dependencies: ", name);
        if (mIsEnabled) {
            mDependencyAnalyzer.beginCoverage(name);
        }
    }
    
    public void finishCollectingDependencies(String name) {
        Log.d("Finish collecting dependencies: ", name);
        if (mIsEnabled) {
            mDependencyAnalyzer.endCoverage(name);
        }
    }

    public boolean isClassAffected(String className) {
        Log.d("Checking if class affected:", className);
        awaitRecord(className);
        // Check if failing tests should be run or all tests are forced.
        if ((mIsForcefailing && wasFailing(className)) || mIsForceall) {
            return true;
        }
        if (!mIsEnabled || mDependencyAnalyzer.isClassAffected(className)) {
            return true;
        }
        if (mRecorder != null && mDependencyAnalyzer.forgetUnsaved(className)) {
            mRecorder.submit(className, () -> mBackgroundStorer.removeUnsaved(className));
        }
        return false;
    }

    public void beginClassCoverage(String className) {
        beginClassCoverage(className, true);
    }

    public void beginClassCoverage(String className, boolean checkGranularity) {
        Log.d("Begin measuring coverage: ", className);
        awaitRecord(className);
        if (mIsEnabled) {
            mDependencyAnalyzer.beginClassCoverage(className);
        }
    }
    
    /**
     * Same as {@link #beginClassCoverage(String)}, but dependencies
     * collected so far are not cleaned; used when test classes run
     * concurrently (each class then gets all dependencies collected
     * in the JVM until it finishes).
     */
    public void beginClassCoverageKeepingCollected(String className) {
        Log.d("Begin measuring coverage (keeping collected): ", className);
        awaitRecord(className);
        if (mIsEnabled) {
            mDependencyAnalyzer.beginClassCoverage(className, false);
        }
    }

    /**
     * Same as {@link #endClassCoverage(String, boolean)}, but collected
     * dependencies are not cleaned after they are saved.
     */
    public void endClassCoverageKeepingCollected(String className, boolean isFailOrError) {
        endClassCoverage(className, isFailOrError, Collections.emptyMap(), false);
    }

    // TEST (METHOD) LEVEL (JUnit 5 method-level selection)

    /**
     * Returns true if the given test (method) of the given test class
     * is affected, or forced to run (force.all, or force.failing if the
     * class failed last time it was run).
     */
    public boolean isTestAffected(String className, String testName) {
        awaitRecord(className);
        if ((mIsForcefailing && wasFailing(className)) || mIsForceall) {
            return true;
        }
        return mIsEnabled ? mDependencyAnalyzer.isTestAffected(className, testName) : true;
    }

    /**
     * Returns dependencies saved for the tests (methods) of the given class.
     */
    public String[] loadTestDependencyURLs(String className) {
        awaitRecord(className);
        return mIsEnabled ? mDependencyAnalyzer.loadTestDependencyURLs(className) : new String[0];
    }

    /**
     * Removes dependencies saved for the tests (methods) of the given class.
     */
    public void removeTestDependencies(String className) {
        if (mRecorder != null) {
            if (!mStorer.isOff()) {
                mRecorder.submit(className, () -> mBackgroundAnalyzer.removeTestDependencies(className));
            }
        } else if (mIsEnabled) {
            mDependencyAnalyzer.removeTestDependencies(className);
        }
    }

    private void endClassCoverage(String className, boolean isFailOrError, Map<String, String[]> testURLs,
            boolean isCleanCollected) {
        Log.d("End measuring coverage: " + className);
        if (!mIsEnabled) {
            mStorer.saveOutcome(className, isFailOrError);
            return;
        }
        String[] urls = CoverageMonitor.getURLs();
        boolean wasUnsaved = mDependencyAnalyzer.forgetUnsaved(className);
        if (mRecorder == null) {
            mStorer.saveOutcome(className, isFailOrError);
            mDependencyAnalyzer.saveRecord(className, () -> mHasher.hashExternalForms(urls), testURLs);
        } else if (!mStorer.isOff()) {
            // After a failed read, the record could lack dependencies.
            // Concurrent test classes: hashLater needs the writer's order.
            synchronized (mRecorder) {
                Supplier<Map<String, String>> checksums = mHasher.hashLater(urls, mBackgroundHasher);
                mRecorder.submit(className, () -> {
                    try {
                        mBackgroundStorer.saveOutcome(className, isFailOrError);
                        mBackgroundAnalyzer.saveRecord(className, checksums, testURLs);
                    } finally {
                        // Windows refuses to delete or rewrite an open jar.
                        mBackgroundHasher.closeJars();
                    }
                });
            }
            if (mDependencyAnalyzer.hasRecord(className) && !wasUnsaved) {
                // The next build could not tell this save was lost.
                mRecorder.await(className);
            }
        }
        // After the checksums: reading the files records them.
        if (isCleanCollected) {
            CoverageMonitor.clean();
        }
    }

    /** What reads a class's record first waits for its save. */
    private void awaitRecord(String className) {
        if (mRecorder != null) {
            mRecorder.await(className);
        }
    }

    private boolean wasFailing(String className) {
        return mStorer.loadFailingClasses().contains(className);
    }
    
    /**
     * Saves info about the results of running the given test class.
     */
    public void endClassCoverage(String className, boolean isFailOrError) {
        endClassCoverage(className, isFailOrError, Collections.emptyMap());
    }

    /**
     * Same as {@link #endClassCoverage(String, boolean)}, with the dependencies of its tests (methods), by name.
     */
    public void endClassCoverage(String className, boolean isFailOrError, Map<String, String[]> testURLs) {
        endClassCoverage(className, isFailOrError, testURLs, true);
    }

    // INTERNAL

    /**
     * Initializes this facade. This method should be invoked only once.
     * 
     * The following steps are performed: 1) load configuration, 2) establish if
     * this Tool is enabled, 3) set paths needed for instrumentation (if
     * instrumentation is enabled and agent is not already present).
     * 
     * @return true if Tool is enabled, false otherwise.
     */
    private boolean initAndReportSuccess() {
        // Load configuration.
        Config.loadConfig();
        // Initialize storer, hashes, and analyzer.
        mStorer = Config.createStorer();
        mHasher = Config.createHasher();
        mDependencyAnalyzer = new DependencyAnalyzer(mHasher, mStorer);
        if (Config.DEFERRED_RECORDING_V) {
            mBackgroundHasher = new Hasher(mHasher);
            mBackgroundStorer = Config.createStorer();
            mBackgroundAnalyzer = new DependencyAnalyzer(mBackgroundHasher, mBackgroundStorer);
            mRecorder = new DeferredRecorder();
        }

        // Establish if Tool is enabled.
        boolean isEnabled = establishIfEnabled();
        // Return if not enabled or code should not be instrumented.
        if (!isEnabled || !Config.X_INSTRUMENT_CODE_V || isCocounitSystemClassLoader()) {
            return isEnabled;
        }

        // Set the agent at runtime if not already set.
        Instrumentation instrumentation = CocounitAgent.getInstrumentation();
        if (instrumentation == null) {
            Log.d("Agent has not been set previously");
            instrumentation = DynamicCocounit.initAgentAtRuntimeAndReportSuccess();
            if (instrumentation == null) {
                Log.d("No Instrumentation object found; enabling Cocounit without using any instrumentation");
                return true;
            }
        } else {
            Log.d("Agent has been set previously");
        }

        return true;
    }

    /**
     * Returns true if current system class loader is {@link CocounitClassLoader}.
     */
    @Research
    private boolean isCocounitSystemClassLoader() {
        ClassLoader systemClassLoader = ClassLoader.getSystemClassLoader();
        return systemClassLoader != null ? systemClassLoader.getClass().getName()
                .equals(Names.COCOUNIT_CLASSLOADER_BIN) : false;
    }

    /**
     * Checks all conditions that define if Tool is enabled or not. Tool is
     * enabled if appropriate flag is set in configuration.
     */
    private static boolean establishIfEnabled() {
        return Config.X_ENABLED_V;
    }
}
