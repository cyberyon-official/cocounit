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

package pro.cyberyon.cocolean.junit5;

import java.util.List;

import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;

/**
 * Maps JUnit Platform test descriptors to the test classes that
 * Cocolean tracks (i.e., the classes for which dependencies are
 * collected and that can be selected/skipped).
 *
 * Cocolean works at the level of test classes.  On the JUnit Platform,
 * a test class is a node whose source is a {@link ClassSource}; we
 * track the outermost such node (e.g., for Jupiter @Nested classes we
 * track the enclosing class), and we ignore:
 * <ul>
 * <li>nodes of the JUnit Vintage engine, because JUnit 4 tests are
 * already handled by the JUnit 4 integration of Cocolean, which
 * intercepts the creation of JUnit 4 runners (also when run by the
 * Vintage engine);</li>
 * <li>nodes of the JUnit Platform Suite engine (@Suite classes), as we
 * want to track the classes in the suite and not the suite itself
 * (similar to how Suite.class is handled for JUnit 4).</li>
 * </ul>
 *
 * Only APIs available since JUnit Platform 1.0 are used here.
 */
final class JUnit5TestClasses {

    /** Type of the unique id segment for engines */
    private static final String ENGINE_SEGMENT_TYPE = "engine";

    /** Id of the JUnit Vintage engine */
    private static final String VINTAGE_ENGINE_ID = "junit-vintage";

    /** Id of the JUnit Platform Suite engine */
    private static final String SUITE_ENGINE_ID = "junit-platform-suite";

    private JUnit5TestClasses() {
    }

    /**
     * Returns the name of the test class if the node with the given
     * id and source corresponds to a test class tracked by Cocolean,
     * null otherwise.
     */
    static String getTrackedClassName(UniqueId uniqueId, TestSource source) {
        if (!(source instanceof ClassSource)) {
            return null;
        }
        String engineId = findEngineId(uniqueId);
        if (engineId == null || engineId.equals(VINTAGE_ENGINE_ID) || engineId.equals(SUITE_ENGINE_ID)) {
            return null;
        }
        String className = ((ClassSource) source).getClassName();
        return className == null || className.isEmpty() ? null : className;
    }

    /**
     * Returns the name of the outermost tracked test class that
     * contains the given descriptor (or is the descriptor itself), or
     * null if the descriptor does not belong to a tracked test class.
     */
    static String findTrackedClassName(TestDescriptor descriptor) {
        String className = null;
        TestDescriptor current = descriptor;
        while (current != null) {
            UniqueId uniqueId = current.getUniqueId();
            String currentClassName = getTrackedClassName(uniqueId, current.getSource().orElse(null));
            if (currentClassName != null) {
                className = currentClassName;
            } else if (className != null && isEngine(uniqueId)) {
                // Do not cross engine boundaries (e.g., suites).
                break;
            }
            current = current.getParent().orElse(null);
        }
        return className;
    }

    /**
     * Returns the name of the test (for method-level selection) if the
     * given source is a method, null otherwise.  The name identifies
     * the method in its declaring class (which differs from the tracked
     * class for @Nested classes and inherited methods), e.g.,
     * "p.ATest#test(int,java.lang.String)".
     */
    static String getTestName(TestSource source) {
        if (!(source instanceof MethodSource)) {
            return null;
        }
        MethodSource methodSource = (MethodSource) source;
        String parameterTypes = methodSource.getMethodParameterTypes();
        return methodSource.getClassName() + "#" + methodSource.getMethodName() + "("
                + (parameterTypes == null ? "" : parameterTypes.replace(" ", "")) + ")";
    }

    /**
     * Returns the name of the outermost test (method) node that contains
     * the given descriptor (or is the descriptor itself) inside its
     * tracked test class, or null if there is no such node.  For
     * example, invocations of a parameterized test belong to the test
     * method.
     */
    static String findTestName(TestDescriptor descriptor) {
        String testName = null;
        TestDescriptor current = descriptor;
        while (current != null) {
            UniqueId uniqueId = current.getUniqueId();
            if (getTrackedClassName(uniqueId, current.getSource().orElse(null)) != null) {
                // Reached a test class (or a @Nested class).
                return testName;
            }
            String currentTestName = getTestName(current.getSource().orElse(null));
            if (currentTestName != null) {
                testName = currentTestName;
            }
            current = current.getParent().orElse(null);
        }
        return null;
    }

    /**
     * Returns the id of the (innermost) engine that the given id
     * belongs to, or null if no engine is found.
     */
    private static String findEngineId(UniqueId uniqueId) {
        String engineId = null;
        for (UniqueId.Segment segment : uniqueId.getSegments()) {
            if (segment.getType().equals(ENGINE_SEGMENT_TYPE)) {
                engineId = segment.getValue();
            }
        }
        return engineId;
    }

    private static boolean isEngine(UniqueId uniqueId) {
        List<UniqueId.Segment> segments = uniqueId.getSegments();
        return !segments.isEmpty() && segments.get(segments.size() - 1).getType().equals(ENGINE_SEGMENT_TYPE);
    }
}
