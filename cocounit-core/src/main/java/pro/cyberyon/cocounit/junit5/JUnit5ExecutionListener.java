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

package pro.cyberyon.cocounit.junit5;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.Cocounit;
import pro.cyberyon.cocounit.log.Log;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import pro.cyberyon.cocounit.util.Types;
import org.junit.platform.engine.ConfigurationParameters;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/**
 * Collects dependencies of test classes run on the JUnit Platform
 * (JUnit 5 and newer); this is the counterpart of
 * {@link pro.cyberyon.cocounit.junit.CoverageRunner} for JUnit 4.
 *
 * Coverage is collected per test class: it starts when the outermost
 * node of a tracked test class starts (see {@link JUnit5TestClasses})
 * and it ends when that node finishes.  Dependencies collected since
 * the previous test class finished (or since the test plan started)
 * are also attributed to the class: the engine prepares a class
 * before starting it (e.g., Jupiter instantiates extensions declared
 * with @ExtendWith, reads static extension fields, and evaluates
 * class-level conditions), similarly to how runners are created
 * before they run in JUnit 4.
 * JUnit's inspection of the test classes is not preparation.
 * The test class is marked as failing if any node inside the class
 * failed (aborted tests, e.g., failed assumptions, are not considered
 * failures, as for JUnit 4).
 *
 * Dependencies are collected per JVM, so they cannot be attributed
 * precisely to test classes that run concurrently.  When test classes
 * may run concurrently (Jupiter parallel execution is enabled, or a
 * class starts while another one is running), the listener switches
 * to a safe mode: collected dependencies are never cleaned, so each
 * class gets all dependencies collected in the JVM until it finishes
 * (a superset of its own dependencies; more tests may be selected,
 * but no affected test is skipped).
 *
 * The listener is registered via ServiceLoader and never throws: any
 * problem is logged and the test run continues.  Its methods may be
 * invoked concurrently, so they are synchronized.
 */
public class JUnit5ExecutionListener implements TestExecutionListener {

    /** Configuration parameter that enables Jupiter parallel execution */
    static final String JUPITER_PARALLEL_ENABLED = "junit.jupiter.execution.parallel.enabled";

    /** Configuration file of the JUnit Platform (on the classpath) */
    private static final String JUNIT_PLATFORM_PROPERTIES = "junit-platform.properties";

    /** Test class being run */
    private static final class ClassRun {
        private final String mClassName;
        private boolean mIsFailing;

        // Method-level selection (sequential mode only).

        /** Dependencies collected outside of tests (e.g., @BeforeAll) */
        private final Set<String> mClassScopeURLs = new HashSet<String>();

        /** Dependencies collected by each test (method) */
        private final Map<String, Set<String>> mTestName2URLs = new HashMap<String, Set<String>>();

        /** Test being run (unique id and name), if any */
        private String mCurrentTestUniqueId;
        private String mCurrentTestName;

        ClassRun(String className) {
            this.mClassName = className;
        }
    }

    /** Started but not finished nodes: unique id to parent unique id */
    private final Map<String, String> mRunningParentIds = new HashMap<String, String>();

    /** Tracked test classes being run, by unique id */
    private final Map<String, ClassRun> mRunningClasses = new HashMap<String, ClassRun>();

    /** True if test classes may run concurrently (see class comment) */
    private boolean mIsConcurrent;

    private TestPlan mTestPlan;

    @Override
    public synchronized void testPlanExecutionStarted(TestPlan testPlan) {
        if (!JUnit5Support.isEnabled()) {
            return;
        }
        try {
            mTestPlan = testPlan;
            // Make sure that Cocounit is initialized before any test runs.
            Cocounit.inst();
            mRunningParentIds.clear();
            mRunningClasses.clear();
            mIsConcurrent = false;
            if (isJupiterParallelExecutionEnabled(testPlan)) {
                enableConcurrentMode(JUPITER_PARALLEL_ENABLED + "=true");
            }
            // Forget what was collected during discovery (e.g., reflection
            // on all test classes); see executionStarted.
            CoverageMonitor.clean();
        } catch (Throwable ex) {
            reportProblem("starting the test plan", ex);
        }
    }

    @Override
    public synchronized void executionStarted(TestIdentifier testIdentifier) {
        if (!JUnit5Support.isEnabled()) {
            return;
        }
        String uniqueId = testIdentifier.getUniqueId();
        mRunningParentIds.put(uniqueId, testIdentifier.getParentId().orElse(null));
        try {
            if (!testIdentifier.getParentId().isPresent() && !mIsConcurrent && !JUnit5Support.isJUnit4CoverageActive()) {
                forgetTestClasses(testIdentifier);
            }
            // Nodes inside a tracked class (e.g., @Nested classes) belong
            // to the class.
            ClassRun owner = findRunningClass(mRunningParentIds.get(uniqueId));
            if (owner != null) {
                startTest(owner, uniqueId, testIdentifier);
                return;
            }
            String className = JUnit5TestClasses.getTrackedClassName(UniqueId.parse(uniqueId),
                    testIdentifier.getSource().orElse(null));
            if (className == null || JUnit5Support.isJUnit4CoverageActive()) {
                return;
            }
            if (!mRunningClasses.isEmpty()) {
                enableConcurrentMode(className + " started while " + mRunningClasses.values().iterator().next().mClassName
                        + " was running");
            }
            mRunningClasses.put(uniqueId, new ClassRun(className));
            if (mIsConcurrent) {
                Cocounit.inst().beginClassCoverageKeepingCollected(className);
            } else {
                // Keep what was collected while the class was prepared.
                String[] preparationURLs = CoverageMonitor.getURLs();
                Cocounit.inst().beginClassCoverage(className);
                CoverageMonitor.addURLs(preparationURLs);
            }
            JUnit5Support.recordTestClassHierarchy(className);
        } catch (Throwable ex) {
            reportProblem("starting " + uniqueId, ex);
        }
    }

    @Override
    public synchronized void executionFinished(TestIdentifier testIdentifier, TestExecutionResult testExecutionResult) {
        if (!JUnit5Support.isEnabled()) {
            return;
        }
        String uniqueId = testIdentifier.getUniqueId();
        try {
            ClassRun owner = findRunningClass(uniqueId);
            if (owner != null && testExecutionResult.getStatus() == TestExecutionResult.Status.FAILED) {
                owner.mIsFailing = true;
            }
            if (owner != null && uniqueId.equals(owner.mCurrentTestUniqueId)) {
                finishTest(owner);
            }
            ClassRun classRun = mRunningClasses.remove(uniqueId);
            if (classRun != null) {
                endClassCoverage(classRun);
            }
        } catch (Throwable ex) {
            reportProblem("finishing " + uniqueId, ex);
        } finally {
            mRunningParentIds.remove(uniqueId);
        }
    }

    @Override
    public synchronized void testPlanExecutionFinished(TestPlan testPlan) {
        // This should not happen, but we do not want to lose the
        // collected info if a class node was never finished.
        try {
            for (ClassRun classRun : mRunningClasses.values()) {
                endClassCoverage(classRun);
            }
        } catch (Throwable ex) {
            reportProblem("finishing the test plan", ex);
        } finally {
            mRunningClasses.clear();
            mRunningParentIds.clear();
        }
    }

    // INTERNAL

    private void forgetTestClasses(TestIdentifier engine) {
        Set<String> urls = new HashSet<String>(Arrays.asList(CoverageMonitor.getURLs()));
        for (TestIdentifier descendant : mTestPlan.getDescendants(engine)) {
            TestSource source = descendant.getSource().orElse(null);
            if (JUnit5TestClasses.getTrackedClassName(UniqueId.parse(descendant.getUniqueId()), source) != null) {
                URL url = Types.getResource(((ClassSource) source).getJavaClass());
                if (url != null) {
                    urls.remove(url.toExternalForm());
                }
            }
        }
        // Only now: the loop above records classes too.
        CoverageMonitor.clean();
        CoverageMonitor.addURLs(toArray(urls));
    }

    /**
     * Returns the tracked class being run that is the node with the
     * given id or one of its ancestors, null if there is no such class.
     */
    private ClassRun findRunningClass(String uniqueId) {
        String current = uniqueId;
        while (current != null) {
            ClassRun classRun = mRunningClasses.get(current);
            if (classRun != null) {
                return classRun;
            }
            current = mRunningParentIds.get(current);
        }
        return null;
    }

    private void endClassCoverage(ClassRun classRun) {
        if (mIsConcurrent) {
            if (Config.JUNIT5_METHOD_SELECTION_V) {
                // Dependencies of tests cannot be separated: forget them,
                // so that all tests of the class are selected next time
                // the class is affected.
                Cocounit.inst().removeTestDependencies(classRun.mClassName);
            }
            Cocounit.inst().endClassCoverageKeepingCollected(classRun.mClassName, classRun.mIsFailing);
        } else if (Config.JUNIT5_METHOD_SELECTION_V) {
            endClassCoverageWithTests(classRun);
        } else {
            Cocounit.inst().endClassCoverage(classRun.mClassName, classRun.mIsFailing);
        }
    }

    // METHOD-LEVEL SELECTION (experimental, junit5.method.selection)
    //
    // Dependencies of a test (method) are those collected while the test
    // runs plus those collected for its class outside of tests (e.g.,
    // static initializers, @BeforeAll), so a test is never skipped when
    // something its class needs changes.  The class dependencies are
    // the union of all of them, including those saved for tests that
    // were not run (not affected), so that the class is selected (e.g.,
    // not excluded by Surefire) when any of its tests is affected.

    /**
     * Starts collecting dependencies of a test (outermost node with a
     * method source inside the class, e.g., a parameterized test with
     * all its invocations).
     */
    private void startTest(ClassRun owner, String uniqueId, TestIdentifier testIdentifier) {
        if (!Config.JUNIT5_METHOD_SELECTION_V || mIsConcurrent || owner.mCurrentTestUniqueId != null) {
            return;
        }
        String testName = JUnit5TestClasses.getTestName(testIdentifier.getSource().orElse(null));
        if (testName == null) {
            return;
        }
        addAll(owner.mClassScopeURLs, CoverageMonitor.getURLs());
        CoverageMonitor.clean();
        owner.mCurrentTestUniqueId = uniqueId;
        owner.mCurrentTestName = testName;
    }

    private void finishTest(ClassRun owner) {
        Set<String> testURLs = owner.mTestName2URLs.get(owner.mCurrentTestName);
        if (testURLs == null) {
            testURLs = new HashSet<String>();
            owner.mTestName2URLs.put(owner.mCurrentTestName, testURLs);
        }
        addAll(testURLs, CoverageMonitor.getURLs());
        CoverageMonitor.clean();
        owner.mCurrentTestUniqueId = null;
        owner.mCurrentTestName = null;
    }

    private void endClassCoverageWithTests(ClassRun classRun) {
        if (classRun.mCurrentTestUniqueId != null) {
            finishTest(classRun);
        }
        addAll(classRun.mClassScopeURLs, CoverageMonitor.getURLs());
        Cocounit cocounit = Cocounit.inst();
        // Class dependencies: everything, including saved dependencies of
        // tests that did not run.
        CoverageMonitor.addURLs(toArray(classRun.mClassScopeURLs));
        for (Set<String> testURLs : classRun.mTestName2URLs.values()) {
            CoverageMonitor.addURLs(toArray(testURLs));
        }
        CoverageMonitor.addURLs(cocounit.loadTestDependencyURLs(classRun.mClassName));
        cocounit.endClassCoverage(classRun.mClassName, classRun.mIsFailing);
        for (Map.Entry<String, Set<String>> entry : classRun.mTestName2URLs.entrySet()) {
            Set<String> urls = new HashSet<String>(entry.getValue());
            urls.addAll(classRun.mClassScopeURLs);
            cocounit.saveTestDependencies(classRun.mClassName, entry.getKey(), toArray(urls));
        }
    }

    private static void addAll(Set<String> set, String[] urls) {
        for (String url : urls) {
            set.add(url);
        }
    }

    private static String[] toArray(Set<String> set) {
        return set.toArray(new String[set.size()]);
    }

    private void enableConcurrentMode(String reason) {
        if (mIsConcurrent) {
            return;
        }
        mIsConcurrent = true;
        Log.w("Cocounit: test classes may run concurrently (" + reason + "); each test class gets all"
                + " dependencies collected in this JVM until it finishes (safe, but fewer tests may be skipped)."
                + "  Prefer forking JVMs (Surefire forkCount) to run test classes in parallel.");
    }

    /**
     * Returns true if Jupiter parallel execution is enabled.  The
     * configuration parameters of the test plan are available since
     * JUnit Platform 1.8; for older versions, we check the system
     * property and the junit-platform.properties file.
     */
    static boolean isJupiterParallelExecutionEnabled(TestPlan testPlan) {
        try {
            // TestPlan.getConfigurationParameters() exists since 1.8.
            Method getConfigurationParameters = TestPlan.class.getMethod("getConfigurationParameters");
            ConfigurationParameters configurationParameters = (ConfigurationParameters) getConfigurationParameters
                    .invoke(testPlan);
            return configurationParameters.getBoolean(JUPITER_PARALLEL_ENABLED).orElse(Boolean.FALSE);
        } catch (NoSuchMethodException ex) {
            // JUnit Platform before 1.8.
        } catch (Throwable ex) {
            Log.w("Cocounit could not read configuration parameters: " + ex);
        }
        if (Boolean.parseBoolean(System.getProperty(JUPITER_PARALLEL_ENABLED))) {
            return true;
        }
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            return false;
        }
        InputStream is = loader.getResourceAsStream(JUNIT_PLATFORM_PROPERTIES);
        if (is == null) {
            return false;
        }
        try {
            Properties properties = new Properties();
            properties.load(is);
            return Boolean.parseBoolean(properties.getProperty(JUPITER_PARALLEL_ENABLED, "false").trim());
        } catch (Exception ex) {
            return false;
        } finally {
            try {
                is.close();
            } catch (Exception ex) {
                // Nothing.
            }
        }
    }

    private void reportProblem(String action, Throwable ex) {
        Log.w("Cocounit could not collect dependencies (" + action + "): " + ex);
        if (Config.DEBUG_V) {
            ex.printStackTrace();
        }
    }
}
