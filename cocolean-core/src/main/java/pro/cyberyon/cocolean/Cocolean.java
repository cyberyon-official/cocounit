/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocolean, a fork of Ekstazi)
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

package pro.cyberyon.cocolean;

import java.io.File;
import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.lang.instrument.UnmodifiableClassException;
import java.util.concurrent.locks.ReentrantLock;

import pro.cyberyon.cocolean.agent.CocoleanAgent;
import pro.cyberyon.cocolean.data.DependencyAnalyzer;
import pro.cyberyon.cocolean.dynamic.DynamicCocolean;
import pro.cyberyon.cocolean.log.Log;
import pro.cyberyon.cocolean.monitor.CoverageMonitor;
import pro.cyberyon.cocolean.research.Research;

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
public final class Cocolean {

    /** The only instance of this class */
    private static Cocolean inst;

    /** Regression data analyzer */
    private DependencyAnalyzer mDependencyAnalyzer;
    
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
    private Cocolean() {
        this.mIsEnabled = initAndReportSuccess();
        Log.d("Tool enabled for this run/VM: " + mIsEnabled);
        this.mTestLock = new ReentrantLock();
        this.mIsForceall = Config.FORCE_ALL_V;
        this.mIsForcefailing = Config.FORCE_FAILING_V;
    }
    
    /**
     * Returns the only instance of this class. This method will construct
     * and initialize the instance if it was not previously constructed.
     */
    public static Cocolean inst() {
        if (inst != null) return inst;
        synchronized (Cocolean.class) {
            if (inst == null) {
                inst = new Cocolean();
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
        // Check if failing tests should be run or all tests are forced.
        if ((wasFailing(className) && mIsForcefailing) || mIsForceall) {
            return true;
        }
        return mIsEnabled ? mDependencyAnalyzer.isClassAffected(className) : true;
    }

    public void beginClassCoverage(String className) {
        beginClassCoverage(className, true);
    }

    public void beginClassCoverage(String className, boolean checkGranularity) {
        Log.d("Begin measuring coverage: ", className);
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
        if (mIsEnabled) {
            mDependencyAnalyzer.beginClassCoverage(className, false);
        }
    }

    /**
     * Same as {@link #endClassCoverage(String, boolean)}, but collected
     * dependencies are not cleaned after they are saved.
     */
    public void endClassCoverageKeepingCollected(String className, boolean isFailOrError) {
        recordOutcome(className, isFailOrError);
        Log.d("End measuring coverage (keeping collected): " + className);
        if (mIsEnabled) {
            mDependencyAnalyzer.endClassCoverage(className, false);
        }
    }

    // TEST (METHOD) LEVEL (JUnit 5 method-level selection)

    /**
     * Returns true if the given test (method) of the given test class
     * is affected, or forced to run (force.all, or force.failing if the
     * class failed last time it was run).
     */
    public boolean isTestAffected(String className, String testName) {
        if ((wasFailing(className) && mIsForcefailing) || mIsForceall) {
            return true;
        }
        return mIsEnabled ? mDependencyAnalyzer.isTestAffected(className, testName) : true;
    }

    /**
     * Saves the given dependencies of the given test (method).
     */
    public void saveTestDependencies(String className, String testName, String[] externalForms) {
        if (mIsEnabled) {
            mDependencyAnalyzer.saveTestDependencies(className, testName, externalForms);
        }
    }

    /**
     * Returns dependencies saved for the tests (methods) of the given class.
     */
    public String[] loadTestDependencyURLs(String className) {
        return mIsEnabled ? mDependencyAnalyzer.loadTestDependencyURLs(className) : new String[0];
    }

    /**
     * Removes dependencies saved for the tests (methods) of the given class.
     */
    public void removeTestDependencies(String className) {
        if (mIsEnabled) {
            mDependencyAnalyzer.removeTestDependencies(className);
        }
    }

    private void endClassCoverage(String className) {
        Log.d("End measuring coverage: " + className);
        if (mIsEnabled) {
            mDependencyAnalyzer.endClassCoverage(className);
        }
    }

    private boolean wasFailing(String className) {
        File testResultsDir = new File(Config.ROOT_DIR_V, Names.TEST_RESULTS_DIR_NAME);
        File outcomeFile = new File(testResultsDir, className);
        return outcomeFile.exists();
    }
    
    /**
     * Saves info about the results of running the given test class.
     */
    public void endClassCoverage(String className, boolean isFailOrError) {
        recordOutcome(className, isFailOrError);
        endClassCoverage(className);
    }

    /**
     * Records if the given test class failed (to support force.failing).
     */
    private void recordOutcome(String className, boolean isFailOrError) {
        File testResultsDir = new File(Config.ROOT_DIR_V, Names.TEST_RESULTS_DIR_NAME);
        File outcomeFile = new File(testResultsDir, className);
        if (isFailOrError) {
            // TODO: long names.
            testResultsDir.mkdirs();
            try {
                outcomeFile.createNewFile();
            } catch (IOException e) {
                Log.e("Unable to create file for a failing test: " + className, e);
            }
        } else {
            outcomeFile.delete();
        }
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
        mDependencyAnalyzer = Config.createDepenencyAnalyzer();

        // Establish if Tool is enabled.
        boolean isEnabled = establishIfEnabled();
        // Return if not enabled or code should not be instrumented.
        if (!isEnabled || !Config.X_INSTRUMENT_CODE_V || isCocoleanSystemClassLoader()) {
            return isEnabled;
        }

        // Set the agent at runtime if not already set.
        Instrumentation instrumentation = CocoleanAgent.getInstrumentation();
        if (instrumentation == null) {
            Log.d("Agent has not been set previously");
            instrumentation = DynamicCocolean.initAgentAtRuntimeAndReportSuccess();
            if (instrumentation == null) {
                Log.d("No Instrumentation object found; enabling Cocolean without using any instrumentation");
                return true;
            }
        } else {
            Log.d("Agent has been set previously");
        }

        return true;
    }

    /**
     * Returns true if current system class loader is {@link CocoleanClassLoader}.
     */
    @Research
    private boolean isCocoleanSystemClassLoader() {
        ClassLoader systemClassLoader = ClassLoader.getSystemClassLoader();
        return systemClassLoader != null ? systemClassLoader.getClass().getName()
                .equals(Names.COCOLEAN_CLASSLOADER_BIN) : false;
    }

    /**
     * Checks all conditions that define if Tool is enabled or not. Tool is
     * enabled if appropriate flag is set in configuration.
     */
    private static boolean establishIfEnabled() {
        return Config.X_ENABLED_V;
    }
}
