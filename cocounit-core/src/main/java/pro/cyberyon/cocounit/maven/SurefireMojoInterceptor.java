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

package pro.cyberyon.cocounit.maven;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.Names;

/**
 * Monitor invoked before Surefire. The purpose of monitoring is to
 * adjust the arguments for Surefire to integrate Cocounit at
 * appropriate places.
 */
public final class SurefireMojoInterceptor extends AbstractMojoInterceptor {

    // Methods in Surefire Mojo.
    private static final String GET_FORK_COUNT = "getForkCount";
    private static final String IS_REUSE_FORKS = "isReuseForks";
    // Fields in Surefire Mojo.
    private static final String EXCLUDES_FIELD = "excludes";
    private static final String PARALLEL_FIELD = "parallel";
    private static final String FORK_MODE_FIELD = "forkMode";
    private static final String USE_SYSTEM_CLASS_LOADER_FIELD = "useSystemClassLoader";

    // Used to check Surefire version (2.7 or higher).
    @SuppressWarnings("unused")
    private static final String GET_RUN_ORDER = "getRunOrder";
    // Used to check Surefire version (2.4 or higher).
    private static final String SKIP_TESTS_FIELD = "skipTests";

    /**
     * This method is invoked before SurefirePlugin execute method.
     * 
     * @param mojo
     *            Surefire plugin.
     * @throws Exception
     *             Always MojoExecutionException.
     */
    public static void execute(Object mojo) throws Exception {
        // Note that the object can be an instance of
        // AbstractSurefireMojo.
        if (!(isSurefirePlugin(mojo) || isFailsafePlugin(mojo))) {
            return;
        }
        // Check if the same object is already invoked.  This may
        // happen (in the future) if execute method is in both
        // AbstractSurefire and SurefirePlugin classes.
        if (isAlreadyInvoked(mojo)) {
            return;
        }
        // The agent stays attached: a module without select is left alone.
        if (!hasField(BASEDIR_FIELD, mojo) || System.getProperty(excludesProperty(mojo)) == null) {
            return;
        }

        // Check if surefire version is supported.
        checkSurefireVersion(mojo);
        // Check surefire configuration.
        checkSurefireConfiguration(mojo);

        try {
            // Update argLine.
            updateArgLine(mojo);
            // Update excludes.
            updateExcludes(mojo);
            // Update parallel.
            updateParallel(mojo);
            // Update useSystemClassLoader.
            updateUseSystemClassLoader(mojo);
        } catch (Exception ex) {
            // This exception should not happen in theory.
            throwMojoExecutionException(mojo, "Unsupported surefire version", ex);
        }
    }

    // INTERNAL

    private static boolean isSurefirePlugin(Object mojo) throws Exception {
        String className = mojo.getClass().getName();
        // SurefirePlugin was renamed to SurefireMojo in Surefire 3.x.
        return className.equals(MavenNames.SUREFIRE_PLUGIN_BIN) || className.equals(MavenNames.SUREFIRE_MOJO_BIN);
    }

    private static boolean isFailsafePlugin(Object mojo) throws Exception {
        return mojo.getClass().getName().equals(MavenNames.FAILSAFE_PLUGIN_BIN);
    }
    
    private static String excludesProperty(Object mojo) throws Exception {
        return internalProperty(EXCLUDES_INTERNAL_PROP, (File) getField(BASEDIR_FIELD, mojo));
    }

    private static boolean isAlreadyInvoked(Object mojo) throws Exception {
        String key = Names.TOOL_NAME + System.identityHashCode(mojo);
        String value = System.getProperty(key);
        System.setProperty(key, "seen");
        return value != null;
    }

    /**
     * Checks that Surefire has all the metohds that are needed, i.e., check
     * Surefire version. Currently we support 2.7 and newer.
     * 
     * Note that "forkMode" is not required: it was deprecated in
     * Surefire 2.14 and removed in 3.0.0-M8 (replaced by "forkCount"
     * and "reuseForks").
     * 
     * @param mojo
     *            Surefire plugin
     * @throws Exception
     *             MojoExecutionException if Surefire version is not supported
     */
    private static void checkSurefireVersion(Object mojo) throws Exception {
        try {
            // Check version specific methods/fields.
            // mojo.getClass().getMethod(GET_RUN_ORDER);
            getField(SKIP_TESTS_FIELD, mojo);
            if (!hasField(FORK_MODE_FIELD, mojo)) {
                // Without forkMode, forking is configured with
                // forkCount (2.14+).
                mojo.getClass().getMethod(GET_FORK_COUNT);
            }

            // We will always require the following.
            getField(ARGLINE_FIELD, mojo);
            getField(EXCLUDES_FIELD, mojo);
        } catch (NoSuchMethodException ex) {
            throwMojoExecutionException(mojo, "Unsupported surefire version.  An alternative is to use select/restore goals.", ex);
        } catch (NoSuchFieldException ex) {
            throwMojoExecutionException(mojo, "Unsupported surefire version.  An alternative is to use select/restore goals.", ex);
        }
    }

    /**
     * Checks that surefire configuration allows integration with
     * Cocounit.  At the moment, we check that forking is enabled.
     */
    private static void checkSurefireConfiguration(Object mojo) throws Exception {
        String forkCount = null;
        try {
            forkCount = invokeAndGetString(GET_FORK_COUNT, mojo);
        } catch (NoSuchMethodException ex) {
            // Nothing: earlier versions (before 2.14) of surefire did
            // not have forkCount.
        }
        String forkMode = null;
        try {
            forkMode = getStringField(FORK_MODE_FIELD, mojo);
        } catch (NoSuchFieldException ex) {
            // Nothing: earlier versions (before 2.1) of surefire did
            // not have forkMode, and it was removed in 3.0.0-M8.
        }
        if ((forkCount != null && forkCount.equals("0"))
                || (forkMode != null && (forkMode.equals("never") || forkMode.equals("none")))) {
            throwMojoExecutionException(mojo,
                    "Fork has to be enabled when running tests with Cocounit; check forkMode and forkCount parameters.",
                    null);
        }
    }

    private static void updateArgLine(Object mojo) throws Exception {
        Config.AgentMode junitMode = isOneVMPerClass(mojo) ? Config.AgentMode.JUNITFORK : Config.AgentMode.JUNIT;
        String currentArgLine = (String) getField(ARGLINE_FIELD, mojo);
        String newArgLine = makeArgLine(mojo, junitMode, currentArgLine);
        setField(ARGLINE_FIELD, mojo, newArgLine);
    }
    
    private static void updateExcludes(Object mojo) throws Exception {
        // Get excludes set by the user (in pom.xml in Surefire).
        List<String> currentExcludes = getListField(EXCLUDES_FIELD, mojo);
        List<String> cocounitExcludes = new ArrayList<String>();
        for (String exclude : System.getProperty(excludesProperty(mojo)).replace("[", "").replace("]", "").split(",")) {
            // Skip empty entries (e.g., when no class is excluded).
            if (!exclude.trim().isEmpty()) {
                cocounitExcludes.add(exclude.trim());
            }
        }
        List<String> newExcludes = cocounitExcludes;
        if (currentExcludes != null) {
            newExcludes.addAll(currentExcludes);
        } else {
            // Add default excludes as specified by Surefire if excludes is not provided by the user.
            newExcludes.add("**/*$*");
        }
        setField(EXCLUDES_FIELD, mojo, newExcludes);
    }

    /**
     * Sets parallel parameter to null if the parameter is different from null
     * and prints a warning.
     * 
     * This method is written in Shanghai'14.
     */
    private static void updateParallel(Object mojo) throws Exception {
        try {
            String currentParallel = getStringField(PARALLEL_FIELD, mojo);
            if (currentParallel != null) {
                warn(mojo, "Cocounit does not support parallel parameter.  This parameter will be set to null for this run.");
                setField(PARALLEL_FIELD, mojo, null);
            }
        } catch (NoSuchFieldException ex) {
            // "parallel" was introduced in Surefire 2.2, so the field
            // may not exist, but we do not fail because default is
            // sequential execution.
        }
    }

    /**
     * Sets useSystemClassLoader parameter to true if it is false and
     * prints a warning.  With false, Surefire loads tests with an
     * isolated class loader that does not see the classes of the
     * Cocounit agent (on the system class path), so Cocounit could not
     * collect dependencies (JUnit 5) or would break tests (JUnit 4).
     */
    private static void updateUseSystemClassLoader(Object mojo) throws Exception {
        try {
            Object useSystemClassLoader = getField(USE_SYSTEM_CLASS_LOADER_FIELD, mojo);
            if (Boolean.FALSE.equals(useSystemClassLoader)) {
                warn(mojo, "Cocounit requires the system class loader.  Parameter useSystemClassLoader will be set to true for this run.");
                setField(USE_SYSTEM_CLASS_LOADER_FIELD, mojo, Boolean.TRUE);
            }
        } catch (NoSuchFieldException ex) {
            // "useSystemClassLoader" was introduced in Surefire 2.3.
        }
    }

    /**
     * Returns true if one test class is executed in one VM.
     * 
     * @param mojo
     *            Mojo
     * @return True if one test class is executed in one VM, false otherwise
     * @throws Exception
     *             If value of the fields cannot be retrieved
     */
    private static boolean isOneVMPerClass(Object mojo) throws Exception {
        // We already know that we fork process (checked in
        // precondition). Threfore if we see reuseForks=false, we know
        // that one class will be run in one VM.
        try {
            return !invokeAndGetBoolean(IS_REUSE_FORKS, mojo);
        } catch (NoSuchMethodException ex) {
            // Nothing: earlier versions (before 2.13) of surefire did
            // not have reuseForks.
            return false;
        }
    }
}
