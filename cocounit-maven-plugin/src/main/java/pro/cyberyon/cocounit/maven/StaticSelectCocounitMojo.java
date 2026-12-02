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

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;

import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import org.apache.maven.project.MavenProject;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;

import java.util.Properties;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

import java.net.URL;
import java.net.URISyntaxException;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.agent.CocounitAgent;
import pro.cyberyon.cocounit.check.AffectedChecker;
import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.util.Types;
import pro.cyberyon.cocounit.util.FileUtil;

import org.codehaus.plexus.util.xml.Xpp3Dom;

/**
 * Creates exclude list and appends it to the exclude file (known to
 * surefire).  We can have cleaner approach when Maven surefire
 * introduced properties for excludes.
 */
public class StaticSelectCocounitMojo extends AbstractCocounitMojo {

    /** Name of the selection report (in the build directory) */
    public static final String SELECTION_REPORT_FILE_NAME = "cocounit-selection.txt";

    /** Status of an affected test class in the selection report */
    public static final String SELECTION_AFFECTED = "affected";

    /** Status of a failing (forced) test class in the selection report */
    public static final String SELECTION_FAILING = "failing";

    /** Status of a skipped test class in the selection report */
    public static final String SELECTION_SKIPPED = "skipped";

    /** List of surefire versions that are not supported */
    private static final String[] sNonSupportedVersions = {"2.0-beta-1", "2.0", "2.1", "2.1.1", "2.1.2", "2.1.3", "2.2", "2.3", "2.3.1", "2.4", "2.4.1", "2.4.2", "2.4.3", "2.5", "2.6", "2.7", "2.7.1", "2.7.2", "2.8", "2.8.1", "2.9", "2.10", "2.11", "2.12", "2.12.1", "2.12.2", "2.12.3", "2.12.4"};

    /**
     * Enable/disable forcing run of tests that failed last time they
     * were run.  When not set, the value of the "force.failing" option
     * of the configuration files (.cocounitrc) is used (default false).
     *
     * @since 4.1.0
     */
    @Parameter(property = "cocounit.forcefailing")
    private Boolean forcefailing;

    /**
     * Enable/disable forcing run of all tests.  When not set, the value
     * of the "force.all" option of the configuration files
     * (.cocounitrc) is used (default false).
     *
     * @since 4.3.0
     */
    @Parameter(property = "cocounit.forceall")
    private Boolean forceall;

    /**
     * Enable/disable (experimental) selection of test methods for JUnit
     * 5+ (JUnit Platform) tests: affected test classes run only their
     * affected test methods.  Ignored for JUnit 3 and 4 tests, which
     * are always selected per test class.  When not set, the value of
     * the "junit5.method.selection" option of the configuration files
     * (.cocounitrc) is used (default false).
     *
     * @since 1.0.0
     */
    @Parameter(property = "cocounit.methodselection")
    private Boolean methodselection;

    /**
     * Additional arguments passed to Cocounit.
     *
     * @since 4.5.1
     */
    @Parameter(property = "cocounit.xargs", defaultValue = "")
    protected String xargs;

    public boolean getForcefailing() {
        return getEffectiveOption(forcefailing, Config.FORCE_FAILING_N);
    }

    public boolean getForceall() {
        return getEffectiveOption(forceall, Config.FORCE_ALL_N);
    }

    public boolean getMethodselection() {
        return getEffectiveOption(methodselection, Config.JUNIT5_METHOD_SELECTION_N);
    }

    /**
     * Returns the options for Cocounit that correspond to the
     * parameters of this mojo (except root directory and mode).  The
     * effective values are always given, so the agent takes the same
     * decisions as this mojo.
     */
    protected String getParameterOptions() {
        return Config.FORCE_ALL_N + "=" + getForceall() +
            "," + Config.FORCE_FAILING_N + "=" + getForcefailing() +
            "," + Config.JUNIT5_METHOD_SELECTION_N + "=" + getMethodselection();
    }

    /**
     * Returns the value of a boolean option as the agent would load it:
     * from the configuration files (.cocounitrc in the user home and in
     * the project base directory, which is the default working
     * directory of Surefire), overridden by the parameter of this mojo
     * if it is set, overridden by "xargs".
     */
    private boolean getEffectiveOption(Boolean parameter, String name) {
        String parameterOption = parameter == null ? null : name + "=" + parameter;
        Properties options = Config.getEffectiveOptions(basedir, parameterOption, getXargs());
        return Boolean.parseBoolean(options.getProperty(name, "false"));
    }

    public String getXargs() {
        return xargs;
    }

    public void execute() throws MojoExecutionException {
        // Check if user explicitly requested to not use Cocounit in
        // this run.
        if (getSkipme()) {
            getLog().info("Cocounit is skipped.");
            return;
        }

        // Check if tests are skipped, and skip Cocounit if true.
        if (getSkipTests()) {
            getLog().info("Tests are skipped.");
            return;
        }

        Plugin surefirePlugin = lookupPlugin(SUREFIRE_PLUGIN_KEY);
        // Get all plugin executions.
        Map<String, PluginExecution> id2Execution = surefirePlugin.getExecutionsAsMap();
        // Check plugin and its parameters.
        checkSurefirePlugin(surefirePlugin);
        checkParameters(surefirePlugin);
        // TODO: check executions in case if we cannot dynamically
        // instrument Surefire.

        boolean isForkMode = isForkMode(surefirePlugin);
        // Include agent to be used during test run.
        addJavaAgent(isForkMode ? Config.AgentMode.JUNITFORK : Config.AgentMode.JUNIT);

        List<String> nonAffectedClasses = computeNonAffectedClasses();
        // Append excludes list to "excludesFile".
        checkParametersInFileMode(surefirePlugin);
        appendExcludesListToExcludesFile(surefirePlugin, nonAffectedClasses);
    }

    // INTERNAL

    protected List<String> computeNonAffectedClasses() {
        List<String> nonAffectedClasses = new ArrayList<String>();
        Set<String> affectedClasses = new TreeSet<String>();
        List<String> forcedClasses = new ArrayList<String>();
        if (!getForceall()) {
            // Create excludes list; we assume that all files are in
            // the parentdir.
            nonAffectedClasses = new ArrayList<String>(
                AffectedChecker.findNonAffectedClasses(parentdir, getRootDirOption(), affectedClasses));

            // Do not exclude recently failing tests if appropriate
            // argument is provided.
            if (getForcefailing()) {
                List<String> recentlyFailingClasses = AffectedChecker.findRecentlyFailingClasses(parentdir, getRootDirOption());
                for (String failing : recentlyFailingClasses) {
                    if (nonAffectedClasses.remove(failing)) {
                        forcedClasses.add(failing);
                    }
                }
            }
        }
        reportSelection(affectedClasses, forcedClasses, nonAffectedClasses);
        return nonAffectedClasses;
    }

    /**
     * Reports the selection: a summary in the log (the test classes at
     * debug level), and the file cocounit-selection.txt in the build
     * directory, which lists the test classes with collected
     * dependencies, one per line, prefixed with their status: affected
     * (run), failing (not affected, but run as it failed last time) or
     * skipped (not affected).  Test classes without collected
     * dependencies (e.g., new ones) always run and are not listed.
     */
    private void reportSelection(Set<String> affectedClasses, List<String> forcedClasses, List<String> nonAffectedClasses) {
        boolean hasDependencies = Config.createRootDir(parentdir).exists();
        if (getForceall()) {
            getLog().info("Cocounit: all tests are run (forceall).");
        } else if (!hasDependencies) {
            getLog().info("Cocounit: no dependencies collected yet, all tests are run.");
        } else {
            getLog().info("Cocounit: " + count(affectedClasses.size(), "affected test class") + " to run"
                    + (forcedClasses.isEmpty() ? "" : ", " + count(forcedClasses.size(), "failing test class") + " forced")
                    + ", " + count(nonAffectedClasses.size(), "test class") + " not affected (skipped).");
        }

        List<String> lines = new ArrayList<String>();
        for (String name : affectedClasses) {
            lines.add(SELECTION_AFFECTED + " " + name);
        }
        for (String name : sorted(toBinaryNames(forcedClasses))) {
            lines.add(SELECTION_FAILING + " " + name);
        }
        for (String name : sorted(toBinaryNames(nonAffectedClasses))) {
            lines.add(SELECTION_SKIPPED + " " + name);
        }
        if (getLog().isDebugEnabled()) {
            for (String line : lines) {
                getLog().debug("Cocounit: " + line);
            }
        }
        writeSelectionReport(lines);
    }

    private void writeSelectionReport(List<String> lines) {
        if (projectBuildDir == null) {
            return;
        }
        File report = new File(projectBuildDir, SELECTION_REPORT_FILE_NAME);
        PrintWriter writer = null;
        try {
            report.getParentFile().mkdirs();
            writer = new PrintWriter(new OutputStreamWriter(new FileOutputStream(report), "UTF-8"));
            writer.println("# Cocounit test selection: affected (run), failing (forced) or skipped.");
            writer.println("# Test classes without collected dependencies always run (not listed).");
            for (String line : lines) {
                writer.println(line);
            }
        } catch (IOException ex) {
            getLog().warn("Cocounit: unable to write " + report, ex);
        } finally {
            if (writer != null) {
                writer.close();
            }
        }
    }

    private static String count(int n, String what) {
        return n + " " + (n == 1 ? what : what.endsWith("ss") ? what + "es" : what + "s");
    }

    /** Converts excludes (e.g., p/ATest.java) to binary class names. */
    private static List<String> toBinaryNames(List<String> excludes) {
        List<String> names = new ArrayList<String>();
        for (String exclude : excludes) {
            String name = exclude.endsWith(".java") ? exclude.substring(0, exclude.length() - ".java".length()) : exclude;
            names.add(name.replace('/', '.'));
        }
        return names;
    }

    private static List<String> sorted(List<String> names) {
        List<String> copy = new ArrayList<String>(names);
        Collections.sort(copy);
        return copy;
    }

    /**
     * Sets property to pass Cocounit agent to surefire plugin.
     */
    private void addJavaAgent(Config.AgentMode junitMode) throws MojoExecutionException {
        try {
            URL agentJarURL = Types.extractJarURL(CocounitAgent.class);
            if (agentJarURL == null) {
                throw new MojoExecutionException("Unable to locate Cocounit agent");
            }
            Properties properties = project.getProperties();
            String oldValue = properties.getProperty(ARG_LINE_PARAM_NAME);
            properties.setProperty(ARG_LINE_PARAM_NAME, prepareCocounitOptions(agentJarURL, junitMode) + " " + (oldValue == null ? "" : oldValue));
        } catch (IOException ex) {
            throw new MojoExecutionException("Unable to set path to agent", ex);
        } catch (URISyntaxException ex) {
            throw new MojoExecutionException("Unable to set path to agent", ex);
        }
    }

    private String prepareCocounitOptions(URL agentJarURL, Config.AgentMode junitMode) throws URISyntaxException {
        String agentAbsolutePath = new File(agentJarURL.toURI().getSchemeSpecificPart()).getAbsolutePath();
        return "-javaagent:" + agentAbsolutePath + "=mode=" + junitMode +
            "," + getParameterOptions() +
            "," + getRootDirOption() +
            (getXargs() == null || getXargs().equals("") ? "" : "," + getXargs());
    }

    protected String getRootDirOption() {
        return "root.dir=" + Config.getRootDirURI(parentdir);
    }

    /**
     * Appends list of classes that should be excluded to the given
     * file.
     */
    private void appendExcludesListToExcludesFile(Plugin plugin, List<String> nonAffectedClasses) throws MojoExecutionException {
        String excludesFileName = extractParamValue(plugin, EXCLUDES_FILE_PARAM_NAME);
        File excludesFileFile = new File(excludesFileName);

        // First restore file in case it has been modified by this
        // plugin before (if 'restore' was not run, or VM crashed).
        restoreExcludesFile(plugin);

        PrintWriter pw = null;
        try {
            // Have to restore original file (on shutdown); see
            // RestoreMojo.
            pw = new PrintWriter(new FileOutputStream(excludesFileFile, true), true);
            pw.println(COCOUNIT_LINE_MARKER);
            for (String exclude : nonAffectedClasses) {
                pw.println(exclude);
            }
            // If "exclude(s)" is not present, we also have to add default value to exclude inner classes.
            if (!isAtLeastOneExcludePresent(plugin)) {
                pw.println("**/*$*");
            }
        } catch (IOException ex) {
            throw new MojoExecutionException("Could not access excludesFile", ex);
        } finally {
            if (pw != null) {
                pw.close();
            }
        }
    }

    @Deprecated
    private boolean hasCocounitExcludesProperty(Plugin plugin) {
        Xpp3Dom configuration = (Xpp3Dom) plugin.getConfiguration();
        if (configuration == null) return false;
        Xpp3Dom excludesDom = configuration.getChild(EXCLUDES_PARAM_NAME);
        if (excludesDom == null) return false;
        for (Xpp3Dom excludeDom : excludesDom.getChildren()) {
            if (excludeDom.getName().equals(EXCLUDE_PARAM_NAME) && excludeDom.getValue().equals(COCOUNIT_EXCLUDES_PROPERTY)) {
                return true;
            }
        }
        return true;
    }

    /**
     * Returns true if "parallel" parameter is ON, false
     * otherwise. This parameter is ON if the value is different from
     * NULL.
     *
     * https://maven.apache.org/surefire/maven-surefire-plugin/examples/fork-options-and-parallel-execution.html
     */
    private boolean isParallelOn(Plugin plugin) throws MojoExecutionException {
        String value = extractParamValue(plugin, PARALLEL_PARAM_NAME);
        // If value is set and it is not an empty string.
        return value != null && !value.equals("");
    }

    /**
     * Returns true if there each test class is executed in its own process.
     */
    private boolean isForkMode(Plugin plugin) throws MojoExecutionException {
        String reuseForksValue = extractParamValue(plugin, REUSE_FORKS_PARAM_NAME);
        return reuseForksValue != null && reuseForksValue.equals("false");
    }

    /**
     * Returns true if fork is disabled, i.e., if we cannot set the
     * agent.
     */
    private boolean isForkDisabled(Plugin plugin) throws MojoExecutionException {
        String forkCountValue = extractParamValue(plugin, FORK_COUNT_PARAM_NAME);
        String forkModeValue = extractParamValue(plugin, FORK_MODE_PARAM_NAME);
        return (forkCountValue != null && forkCountValue.equals("0")) ||
            (forkModeValue != null && forkModeValue.equals("never"));
    }

    private boolean isExcludesFilePresent(Plugin plugin) throws MojoExecutionException {
        String excludesFileValue = extractParamValue(plugin, EXCLUDES_FILE_PARAM_NAME);
        return excludesFileValue != null;
    }

    /**
     * Returns true if at least one "exclude" is present (in "excludes").
     */
    private boolean isAtLeastOneExcludePresent(Plugin plugin) throws MojoExecutionException {
        Xpp3Dom configuration = (Xpp3Dom) plugin.getConfiguration();
        if (configuration == null) return false;
        Xpp3Dom excludesDom = configuration.getChild(EXCLUDES_PARAM_NAME);
        if (excludesDom == null) return false;
        for (Xpp3Dom excludeDom : excludesDom.getChildren()) {
            if (excludeDom.getName().equals(EXCLUDE_PARAM_NAME)) return true;
        }
        return false;
    }

    // CHECKS

    /**
     * Checks that all parameters are set as expected.
     */
    private void checkParameters(Plugin plugin) throws MojoExecutionException {
        // Fail if 'parallel' parameter is used.
        if (isParallelOn(plugin)) {
            throw new MojoExecutionException("Cocounit currently does not support parallel parameter");
        }
        // Fail if fork is disabled.
        if (isForkDisabled(plugin)) {
            throw new MojoExecutionException("forkCount has to be at least 1");
        }
    }

    /**
     * Checks that proper parameters are set in pom.xml that are
     * needed to pass list of classes to exclude.  The execution is in
     * "File" mode if 'excludesFile' is set in surefire configuration.
     * The problem with this mode is that we may override an already
     * existing file (and only one 'excludeFile' can be specified.
     * Although reverting the file may be an option, we may go to
     * inconsistent state if JVM crashes.
     */
    private void checkParametersInFileMode(Plugin plugin) throws MojoExecutionException {
        if (!isExcludesFilePresent(plugin)) {
            throw new MojoExecutionException("excludesFile must be set when forking JVM for each test class");
        }
    }

    /**
     * Checks that proper parameters are set in pom.xml that are
     * needed to pass list of classes to exclude.  The execution is in
     * "Property" mode if property "cocounit.surefire.excludes" is
     * available and if that parameter is used in <excludes> of
     * surefire plugin.
     *
     * This method is deprecated as properties are expanded when Maven
     * starts, so we cannot modify.
     */
    @Deprecated
    private void checkParametersInPropertyMode(Plugin plugin) throws MojoExecutionException {
        if (!hasCocounitExcludesProperty(plugin)) {
            throw new MojoExecutionException("Property " + COCOUNIT_EXCLUDES_PROPERTY + " has to be used in exclude");
        }
    }

    private void checkSurefirePlugin(Plugin plugin) throws MojoExecutionException {
        checkSurefirePlugin(plugin, sNonSupportedVersions, "2.13");
    }

    /**
     * Check if surefire plugin is available and if correct version is
     * used (we require 2.13 or higher, as previous versions do not
     * support excludesFile).
     */
    protected void checkSurefirePlugin(Plugin plugin, String[] nonSupportedVersions, String minSupported) throws MojoExecutionException {
        // Check if plugin is available.
        if (plugin == null) {
            throw new MojoExecutionException("Surefire plugin not avaialble");
        }
        String version = plugin.getVersion();
        for (String nonSupportedVersion : nonSupportedVersions) {
            if (version.equals(nonSupportedVersion)) {
                throw new MojoExecutionException("Not supported surefire version; version has to be " + minSupported + " or higher");
            }
        }
    }
}
