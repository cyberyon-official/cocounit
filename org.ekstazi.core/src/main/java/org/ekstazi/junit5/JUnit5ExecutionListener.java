/*
 * Copyright 2014-present Milos Gligoric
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

package org.ekstazi.junit5;

import org.ekstazi.Config;
import org.ekstazi.Ekstazi;
import org.ekstazi.log.Log;
import org.ekstazi.monitor.CoverageMonitor;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/**
 * Collects dependencies of test classes run on the JUnit Platform
 * (JUnit 5 and newer); this is the counterpart of
 * {@link org.ekstazi.junit.CoverageRunner} for JUnit 4.
 *
 * Coverage is collected per test class: it starts when the outermost
 * node of a tracked test class starts (see {@link JUnit5TestClasses})
 * and it ends when that node finishes.  Dependencies collected since
 * the previous test class finished (or since the test plan started)
 * are also attributed to the class: the engine prepares a class
 * before starting it (e.g., Jupiter instantiates extensions declared
 * with @ExtendWith, reads static extension fields, and evaluates
 * class-level conditions), similarly to how runners are created
 * before they run in JUnit 4.  The test class is marked as
 * failing if any node inside the class failed (aborted tests, e.g.,
 * failed assumptions, are not considered failures, as for JUnit 4).
 *
 * Like for JUnit 4, we assume that test classes are run sequentially
 * in one JVM (Ekstazi does not support parallel execution).
 *
 * The listener is registered via ServiceLoader and never throws: any
 * problem is logged and the test run continues.
 */
public class JUnit5ExecutionListener implements TestExecutionListener {

    /** Unique id of the test class currently being run (if any) */
    private String mCurrentUniqueId;

    /** Name of the test class currently being run (if any) */
    private String mCurrentClassName;

    /** True if any test in the current test class failed */
    private boolean mIsCurrentFailing;

    @Override
    public void testPlanExecutionStarted(TestPlan testPlan) {
        if (!JUnit5Support.isEnabled()) {
            return;
        }
        // Make sure that Ekstazi is initialized before any test runs.
        Ekstazi.inst();
        warnIfParallelExecution();
        // Forget what was collected during discovery (e.g., reflection on
        // all test classes); see executionStarted.
        CoverageMonitor.clean();
    }

    @Override
    public void executionStarted(TestIdentifier testIdentifier) {
        if (!JUnit5Support.isEnabled() || mCurrentUniqueId != null) {
            return;
        }
        try {
            String className = JUnit5TestClasses.getTrackedClassName(UniqueId.parse(testIdentifier.getUniqueId()),
                    testIdentifier.getSource().orElse(null));
            if (className == null || JUnit5Support.isJUnit4CoverageActive()) {
                return;
            }
            mCurrentUniqueId = testIdentifier.getUniqueId();
            mCurrentClassName = className;
            mIsCurrentFailing = false;
            // Keep what was collected while the class was prepared.
            String[] preparationURLs = CoverageMonitor.getURLs();
            Ekstazi.inst().beginClassCoverage(className);
            CoverageMonitor.addURLs(preparationURLs);
            JUnit5Support.recordTestClassHierarchy(className);
        } catch (Throwable ex) {
            reportProblem("starting", ex);
        }
    }

    @Override
    public void executionFinished(TestIdentifier testIdentifier, TestExecutionResult testExecutionResult) {
        if (mCurrentUniqueId == null) {
            return;
        }
        try {
            if (testExecutionResult.getStatus() == TestExecutionResult.Status.FAILED) {
                mIsCurrentFailing = true;
            }
            if (mCurrentUniqueId.equals(testIdentifier.getUniqueId())) {
                endCurrentClassCoverage();
            }
        } catch (Throwable ex) {
            reportProblem("finishing", ex);
        }
    }

    @Override
    public void testPlanExecutionFinished(TestPlan testPlan) {
        // This should not happen, but we do not want to lose the
        // collected info if the class node was never finished.
        if (mCurrentUniqueId == null) {
            return;
        }
        try {
            endCurrentClassCoverage();
        } catch (Throwable ex) {
            reportProblem("finishing", ex);
        }
    }

    // INTERNAL

    private void endCurrentClassCoverage() {
        String className = mCurrentClassName;
        boolean isFailing = mIsCurrentFailing;
        mCurrentUniqueId = null;
        mCurrentClassName = null;
        mIsCurrentFailing = false;
        Ekstazi.inst().endClassCoverage(className, isFailing);
    }

    /**
     * Jupiter can run tests in parallel; Ekstazi collects dependencies
     * per JVM, so dependencies of concurrently run classes would be
     * mixed.
     */
    private static void warnIfParallelExecution() {
        if (Boolean.parseBoolean(System.getProperty("junit.jupiter.execution.parallel.enabled"))) {
            Log.w("Ekstazi does not support parallel execution of tests (junit.jupiter.execution.parallel.enabled)"
                    + "; collected dependencies may be imprecise.");
        }
    }

    private void reportProblem(String action, Throwable ex) {
        Log.w("Ekstazi could not collect dependencies (" + action + " " + mCurrentClassName + "): " + ex);
        if (Config.DEBUG_V) {
            ex.printStackTrace();
        }
    }
}
