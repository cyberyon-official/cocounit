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

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import pro.cyberyon.cocounit.log.Log;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;

/**
 * Entry point for the JUnit Platform (JUnit 5 and newer) support that
 * does not depend on any JUnit Platform class, so it can be safely
 * used by the agent even when the JUnit Platform is not on the
 * classpath.
 *
 * The JUnit Platform integration itself ({@link JUnit5ExecutionListener}
 * and {@link JUnit5AffectedFilter}) is registered via ServiceLoader
 * (META-INF/services) from the Cocounit jar.  Because the agent jar is
 * appended to the system class path, the integration is visible to
 * any JUnit Platform launcher started in a JVM with the Cocounit
 * agent.  The integration is active only if the agent was started in
 * one of the JUnit modes (see {@link #enable()}); otherwise (e.g., the
 * Cocounit jar is simply on the classpath) it does nothing.
 */
public final class JUnit5Support {

    /** Name of the JUnit 4 runner used by Cocounit to collect coverage */
    private static final String JUNIT4_COVERAGE_RUNNER_BIN = "pro.cyberyon.cocounit.junit.CoverageRunner";

    /** Flag set by the agent when started in one of the JUnit modes */
    private static volatile boolean sEnabled = false;

    /** Class of the JUnit Platform launcher configuration */
    private static final String LAUNCHER_CONFIG_BIN = "org.junit.platform.launcher.core.LauncherConfig";

    /** Method of LauncherConfig added in JUnit Platform 1.7 */
    private static final String POST_DISCOVERY_FILTER_AUTO_REGISTRATION_MNAME = "isPostDiscoveryFilterAutoRegistrationEnabled";

    /** Package of the JUnit Platform Suite engine */
    private static final String SUITE_ENGINE_PACKAGE = "org.junit.platform.suite.engine.";

    /** Filter interface of the JUnit Platform */
    private static final String FILTER_BIN = "org.junit.platform.engine.Filter";

    /** Name of the Cocounit post-discovery filter */
    private static final String AFFECTED_FILTER_BIN = "pro.cyberyon.cocounit.junit5.JUnit5AffectedFilter";

    /** Discovery request builders to which the filter was added */
    private static final Set<Object> sBuildersWithFilter = Collections.newSetFromMap(new WeakHashMap<Object, Boolean>());

    /** Per class loader: true if post-discovery filters are registered via ServiceLoader */
    private static final Map<ClassLoader, Boolean> sIsFilterAutoRegistered = new ConcurrentHashMap<ClassLoader, Boolean>();

    private JUnit5Support() {
    }

    /**
     * Enables the JUnit Platform integration.  Invoked by the agent
     * when started in JUnit mode.
     */
    public static void enable() {
        sEnabled = true;
    }

    /**
     * Returns true if the JUnit Platform integration should be active
     * in this JVM, false otherwise.
     */
    public static boolean isEnabled() {
        return sEnabled;
    }

    /**
     * Invoked (from instrumented code) when a JUnit Platform discovery
     * request is about to be built by LauncherDiscoveryRequestBuilder
     * (which is how build tools create requests).  JUnit Platform 1.7+
     * registers {@link JUnit5AffectedFilter} via ServiceLoader; for
     * older versions, the filter is added to the request here so that
     * non-affected test classes are also skipped when they are not
     * excluded by the build tool (e.g., Surefire with -Dtest).  The
     * filter is also added to the requests of the JUnit Platform Suite
     * engine, whose launcher ignores the filters registered via
     * ServiceLoader, so that non-affected classes of a @Suite are
     * skipped.
     *
     * @param builder
     *            LauncherDiscoveryRequestBuilder
     */
    public static void beforeDiscoveryRequestBuilt(Object builder) {
        if (!isEnabled() || builder == null) {
            return;
        }
        try {
            ClassLoader loader = builder.getClass().getClassLoader();
            // The launcher of the JUnit Platform Suite engine (@Suite)
            // does not apply the filters registered via ServiceLoader.
            if (isPostDiscoveryFilterAutoRegistered(loader) && !isCalledFromSuiteEngine()) {
                return;
            }
            synchronized (sBuildersWithFilter) {
                if (!sBuildersWithFilter.add(builder)) {
                    // build() invoked again on the same builder.
                    return;
                }
            }
            Object filter = Class.forName(AFFECTED_FILTER_BIN).newInstance();
            Class<?> filterInterface = Class.forName(FILTER_BIN, false, loader);
            Object filters = Array.newInstance(filterInterface, 1);
            Array.set(filters, 0, filter);
            builder.getClass().getMethod("filters", filters.getClass()).invoke(builder, filters);
        } catch (Throwable ex) {
            Log.w("Cocounit could not add its post-discovery filter: " + ex);
        }
    }

    /**
     * Returns true if the current thread runs code of the JUnit
     * Platform Suite engine, which discovers the tests of a @Suite
     * with its own launcher.
     */
    private static boolean isCalledFromSuiteEngine() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (element.getClassName().startsWith(SUITE_ENGINE_PACKAGE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the JUnit Platform loaded by the given class
     * loader registers post-discovery filters via ServiceLoader (since
     * JUnit Platform 1.7).
     */
    private static boolean isPostDiscoveryFilterAutoRegistered(ClassLoader loader) {
        ClassLoader key = loader == null ? ClassLoader.getSystemClassLoader() : loader;
        Boolean isAutoRegistered = sIsFilterAutoRegistered.get(key);
        if (isAutoRegistered == null) {
            try {
                Class.forName(LAUNCHER_CONFIG_BIN, false, loader).getMethod(POST_DISCOVERY_FILTER_AUTO_REGISTRATION_MNAME);
                isAutoRegistered = true;
            } catch (Throwable ex) {
                isAutoRegistered = false;
            }
            sIsFilterAutoRegistered.put(key, isAutoRegistered);
        }
        return isAutoRegistered;
    }

    /**
     * Returns true if a test class is currently being run by the JUnit
     * 4 integration (e.g., a JUnit 4 runner that starts a JUnit Platform
     * launcher internally).  In such case, the JUnit 4 integration
     * already collects the dependencies, and the JUnit Platform
     * integration should not interfere.
     */
    static boolean isJUnit4CoverageActive() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (element.getClassName().equals(JUNIT4_COVERAGE_RUNNER_BIN)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Records the given test class, its superclasses, and its
     * interfaces as dependencies of the test class currently being
     * run.  Code executed by tests is already recorded by the
     * instrumentation, but this ensures that changes to the test class
     * (hierarchy) itself are detected even if no test method was
     * executed (e.g., all tests were disabled or aborted).
     */
    static void recordTestClassHierarchy(String className) {
        Class<?> clz = loadClass(className);
        if (clz == null) {
            return;
        }
        List<Class<?>> pending = new ArrayList<Class<?>>();
        pending.add(clz);
        while (!pending.isEmpty()) {
            Class<?> current = pending.remove(pending.size() - 1);
            if (current == null || current == Object.class) {
                continue;
            }
            CoverageMonitor.t(current);
            pending.add(current.getSuperclass());
            for (Class<?> iface : current.getInterfaces()) {
                pending.add(iface);
            }
        }
    }

    private static Class<?> loadClass(String className) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try {
            return Class.forName(className, false, loader);
        } catch (Throwable ex) {
            return null;
        }
    }
}
