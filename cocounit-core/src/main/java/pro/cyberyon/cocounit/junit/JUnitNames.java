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

package pro.cyberyon.cocounit.junit;

/**
 * Names for JUnit package.
 */
public final class JUnitNames {
    public static final String RUNNER_BUILDER_VM = "org/junit/runners/model/RunnerBuilder";
    public static final String RUNNER_FOR_CLASS_METHOD = "runnerForClass";

    public static final String JUNIT4_MONITOR_BIN = "pro.cyberyon.cocounit.junit.JUnit4Monitor";
    public static final String JUNIT4_MONITOR_VM = "pro/cyberyon/cocounit/junit/JUnit4Monitor";
    public static final String JUNIT3_MONITOR_BIN = "pro.cyberyon.cocounit.junit.JUnit3Monitor";
    public static final String JUNIT3_MONITOR_VM = "pro/cyberyon/cocounit/junit/JUnit3Monitor";

    /** Packages of the JUnit Platform and JUnit Jupiter (JUnit 5+) */
    public static final String JUNIT_PLATFORM_PACKAGE_VM = "org/junit/platform/";
    public static final String JUNIT_JUPITER_PACKAGE_VM = "org/junit/jupiter/";

    /** Builder of discovery requests of the JUnit Platform launcher */
    public static final String DISCOVERY_REQUEST_BUILDER_VM = "org/junit/platform/launcher/core/LauncherDiscoveryRequestBuilder";
    public static final String DISCOVERY_REQUEST_BUILD_MNAME = "build";
    public static final String DISCOVERY_REQUEST_BUILD_MDESC = "()Lorg/junit/platform/launcher/LauncherDiscoveryRequest;";
    public static final String JUNIT5_SUPPORT_VM = "pro/cyberyon/cocounit/junit5/JUnit5Support";
    public static final String BEFORE_DISCOVERY_REQUEST_BUILT_MNAME = "beforeDiscoveryRequestBuilt";

    /** Inspects the test classes, then runs them (1.3+) */
    public static final String HIERARCHICAL_TEST_EXECUTOR_VM = "org/junit/platform/engine/support/hierarchical/HierarchicalTestExecutor";
    public static final String NODE_TREE_WALKER_VM = "org/junit/platform/engine/support/hierarchical/NodeTreeWalker";
    public static final String NODE_TREE_WALK_MNAME = "walk";

    /** Test descriptor of a @Suite (JUnit Platform Suite engine) */
    public static final String SUITE_TEST_DESCRIPTOR_VM = "org/junit/platform/suite/engine/SuiteTestDescriptor";
    /** Field of SuiteTestDescriptor: fail if the suite has no tests (1.9+) */
    public static final String FAIL_IF_NO_TESTS_FIELD = "failIfNoTests";
    public static final String JUNIT5_SUITES_VM = "pro/cyberyon/cocounit/junit5/JUnit5Suites";
    public static final String FAIL_IF_NO_TESTS_MNAME = "failIfNoTests";
}
