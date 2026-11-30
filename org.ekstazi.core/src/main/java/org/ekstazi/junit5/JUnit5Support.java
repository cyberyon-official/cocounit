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

import java.util.ArrayList;
import java.util.List;

import org.ekstazi.monitor.CoverageMonitor;

/**
 * Entry point for the JUnit Platform (JUnit 5 and newer) support that
 * does not depend on any JUnit Platform class, so it can be safely
 * used by the agent even when the JUnit Platform is not on the
 * classpath.
 *
 * The JUnit Platform integration itself ({@link JUnit5ExecutionListener}
 * and {@link JUnit5AffectedFilter}) is registered via ServiceLoader
 * (META-INF/services) from the Ekstazi jar.  Because the agent jar is
 * appended to the system class path, the integration is visible to
 * any JUnit Platform launcher started in a JVM with the Ekstazi
 * agent.  The integration is active only if the agent was started in
 * one of the JUnit modes (see {@link #enable()}); otherwise (e.g., the
 * Ekstazi jar is simply on the classpath) it does nothing.
 */
public final class JUnit5Support {

    /** Name of the JUnit 4 runner used by Ekstazi to collect coverage */
    private static final String JUNIT4_COVERAGE_RUNNER_BIN = "org.ekstazi.junit.CoverageRunner";

    /** Flag set by the agent when started in one of the JUnit modes */
    private static volatile boolean sEnabled = false;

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
