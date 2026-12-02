/*
 * Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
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

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.UniqueId;

/**
 * Support for @Suite classes of the JUnit Platform Suite engine.
 *
 * The filters of the launcher are applied to the tests of a suite, so
 * Cocounit removes the non-affected ones; but a suite without tests
 * fails (@Suite(failIfNoTests = true), the default, since JUnit
 * Platform 1.9).  The suite engine is instrumented (see JUnitCFT) to
 * check, with {@link #failIfNoTests(Object, boolean)}, if the suite has
 * no tests because Cocounit removed them.
 */
public final class JUnit5Suites {

    /** Type of the unique id segment of a @Suite */
    private static final String SUITE_SEGMENT_TYPE = "suite";

    /** Unique ids of the suites from which Cocounit removed tests */
    private static final Set<String> sSuitesWithExcludedTests =
        Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    private JUnit5Suites() {
    }

    /**
     * Records that Cocounit removed the test with the given id (not
     * affected); if the test belongs to (nested) suites, they may have
     * no test left.
     */
    static void recordExcludedTest(UniqueId uniqueId) {
        UniqueId prefix = null;
        for (UniqueId.Segment segment : uniqueId.getSegments()) {
            prefix = prefix == null ? UniqueId.root(segment.getType(), segment.getValue()) : prefix.append(segment.getType(), segment.getValue());
            if (segment.getType().equals(SUITE_SEGMENT_TYPE)) {
                sSuitesWithExcludedTests.add(prefix.toString());
            }
        }
    }

    /**
     * Invoked (from instrumented code) when the JUnit Platform Suite
     * engine checks if a suite has to fail because it has no tests:
     * returns false if Cocounit removed tests from the suite, i.e., if
     * the suite may have no tests because none is affected.
     *
     * @param suiteDescriptor
     *            SuiteTestDescriptor
     * @param failIfNoTests
     *            Value given by the suite
     */
    public static boolean failIfNoTests(Object suiteDescriptor, boolean failIfNoTests) {
        return failIfNoTests && !hasExcludedTests(suiteDescriptor);
    }

    /**
     * Same as {@link #failIfNoTests(Object, boolean)}, for the versions
     * of the JUnit Platform that store the value as a Boolean.
     */
    public static Boolean failIfNoTests(Object suiteDescriptor, Boolean failIfNoTests) {
        if (failIfNoTests != null && failIfNoTests.booleanValue() && hasExcludedTests(suiteDescriptor)) {
            return Boolean.FALSE;
        }
        return failIfNoTests;
    }

    private static boolean hasExcludedTests(Object suiteDescriptor) {
        return suiteDescriptor instanceof TestDescriptor
            && sSuitesWithExcludedTests.contains(((TestDescriptor) suiteDescriptor).getUniqueId().toString());
    }
}
