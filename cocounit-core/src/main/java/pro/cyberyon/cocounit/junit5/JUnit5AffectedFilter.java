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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.Cocounit;
import pro.cyberyon.cocounit.log.Log;
import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.launcher.PostDiscoveryFilter;

/**
 * Removes tests of test classes that are not affected by the changes
 * since the last run; this is the counterpart of
 * {@link pro.cyberyon.cocounit.junit.AffectingBuilder} for JUnit 4.
 *
 * When Cocounit is used from Maven, non-affected test classes are
 * already excluded by Surefire, so this filter is a second line of
 * defense, e.g., when excludes are ignored because specific tests are
 * requested (-Dtest=...).
 *
 * Post-discovery filters are registered via ServiceLoader since JUnit
 * Platform 1.7 (JUnit 5.7); with older versions, the filter is added
 * to discovery requests when they are built (see
 * {@link JUnit5Support#beforeDiscoveryRequestBuilt(Object)}).
 */
public class JUnit5AffectedFilter implements PostDiscoveryFilter {

    /** Result of checking if a test class is affected (per class) */
    private final Map<String, Boolean> mClassName2Affected = new ConcurrentHashMap<String, Boolean>();

    /** Result of checking if a test (method) is affected (method-level selection) */
    private final Map<String, Boolean> mTestName2Affected = new ConcurrentHashMap<String, Boolean>();

    @Override
    public FilterResult apply(TestDescriptor descriptor) {
        if (!JUnit5Support.isEnabled()) {
            return FilterResult.included("Cocounit is not enabled");
        }
        try {
            String className = JUnit5TestClasses.findTrackedClassName(descriptor);
            if (className == null) {
                return FilterResult.included("Not a test class tracked by Cocounit");
            }
            Boolean isAffected = mClassName2Affected.get(className);
            if (isAffected == null) {
                isAffected = Cocounit.inst().isClassAffected(className);
                mClassName2Affected.put(className, isAffected);
            }
            if (!isAffected) {
                JUnit5Suites.recordExcludedTest(descriptor.getUniqueId());
                return FilterResult.excluded("Not affected by changes (Cocounit)");
            }
            if (Config.JUNIT5_METHOD_SELECTION_V) {
                String testName = JUnit5TestClasses.findTestName(descriptor);
                if (testName != null) {
                    String key = className + "." + testName;
                    Boolean isTestAffected = mTestName2Affected.get(key);
                    if (isTestAffected == null) {
                        isTestAffected = Cocounit.inst().isTestAffected(className, testName);
                        mTestName2Affected.put(key, isTestAffected);
                    }
                    if (!isTestAffected) {
                        JUnit5Suites.recordExcludedTest(descriptor.getUniqueId());
                        return FilterResult.excluded("Test not affected by changes (Cocounit)");
                    }
                }
            }
            return FilterResult.included("Affected by changes");
        } catch (Throwable ex) {
            Log.w("Cocounit could not check if " + descriptor.getUniqueId() + " is affected: " + ex);
            return FilterResult.included("Cocounit could not check if affected");
        }
    }
}
