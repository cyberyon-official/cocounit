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

import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;

import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import org.apache.maven.project.DefaultDependencyResolutionRequest;
import org.apache.maven.project.DependencyResolutionException;
import org.apache.maven.project.DependencyResolutionResult;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectDependenciesResolver;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.eclipse.aether.graph.Dependency;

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
import java.util.function.Consumer;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URISyntaxException;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.agent.CocounitAgent;
import pro.cyberyon.cocounit.check.AffectedChecker;
import pro.cyberyon.cocounit.data.Storer;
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
     * were run.
     *
     * @since 4.1.0
     */
    @Parameter(property = "cocounit.forcefailing", defaultValue = "false")
    private boolean forcefailing;

    /**
     * Enable/disable forcing run of all tests.
     *
     * @since 4.3.0
     */
    @Parameter(property = "cocounit.forceall", defaultValue = "false")
    private boolean forceall;

    /**
     * Enable/disable (experimental) selection of test methods for JUnit
     * 5+ (JUnit Platform) tests: affected test classes run only their
     * affected test methods.  Ignored for JUnit 3 and 4 tests, which
     * are always selected per test class.
     *
     * @since 1.0.0
     */
    @Parameter(property = "cocounit.methodselection", defaultValue = "false")
    private boolean methodselection;

    /**
     * Extensions of the files (e.g., json) to record when tests read
     * them, so a test runs again when one of them changes.  On Java 18
     * to 23, the test JVM needs -Djava.security.manager=allow.  Not
     * available from Java 24.
     *
     * @since 1.0.0
     */
    @Parameter(property = "cocounit.tracking")
    private List<String> tracking;

    /**
     * Enable/disable recording a test class in the background while the
     * next one runs.  Gains nothing with reuseForks=false.
     *
     * @since 2.2.0
     */
    @Parameter(property = "cocounit.deferredrecording", defaultValue = "false")
    private boolean deferredrecording;

    /**
     * Additional options of the selection and of the test JVMs
     * (name=value, separated by commas), which override the parameters.
     *
     * @since 4.5.1
     */
    @Parameter(property = "cocounit.xargs", defaultValue = "")
    protected String xargs;

    @Parameter(defaultValue = "${session}", readonly = true)
    protected MavenSession session;

    @Component
    private ProjectDependenciesResolver dependenciesResolver;

    public boolean getForcefailing() {
        return isOn(Config.FORCE_FAILING_N);
    }

    public boolean getForceall() {
        return isOn(Config.FORCE_ALL_N) || !isOn(Config.X_ENABLED_N);
    }

    /**
     * Returns the options of the selection and of the test JVMs: the
     * parameters of this mojo, overridden by "xargs".
     */
    protected String getOptions() {
        return Config.X_ENABLED_N + "=true" +
            "," + Config.FORCE_ALL_N + "=" + forceall +
            "," + Config.FORCE_FAILING_N + "=" + forcefailing +
            "," + Config.JUNIT5_METHOD_SELECTION_N + "=" + methodselection +
            "," + Config.DEFERRED_RECORDING_N + "=" + deferredrecording +
            "," + Config.BUILD_N + "=" + session.getRequest().getStartTime().getTime() +
            (tracking == null || tracking.isEmpty() ? "" : "," + Config.DEPENDENCIES_NIO_N + "=" + String.join(":", tracking)) +
            ",root.dir=" + Config.getRootDirURI(parentdir) +
            (getXargs() == null || getXargs().equals("") ? "" : "," + getXargs());
    }

    protected boolean isOn(String option) {
        return Boolean.parseBoolean(Config.unpackOptions(getOptions()).getProperty(option));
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
        addJavaAgent(isForkMode ? Config.AgentMode.JUNITFORK : Config.AgentMode.JUNIT, surefirePlugin.getVersion());

        List<String> nonAffectedClasses = computeNonAffectedClasses();
        // Append excludes list to "excludesFile".
        checkParametersInFileMode(surefirePlugin);
        appendExcludesListToExcludesFile(surefirePlugin, nonAffectedClasses);
    }

    // INTERNAL

    protected List<String> computeNonAffectedClasses() throws MojoExecutionException {
        // Any goal here can warn: its build end re-arms it.
        DynamicSelectCocounitMojo.releaseAtSessionEnd(session.getRequest());
        List<String> nonAffectedClasses = new ArrayList<String>();
        Set<String> affectedClasses = new TreeSet<String>();
        List<String> forcedClasses = new ArrayList<String>();
        if (!getForceall()) {
            String options = getOptions();
            Consumer<String> debugLog = isOn(Config.DEBUG_N) ? line -> getLog().debug("Cocounit: " + line) : line -> { };
            // Surefire runs the test JVM in basedir by default.
            URLClassLoader classPath = openTestClassPath();
            try {
                nonAffectedClasses = new ArrayList<String>(
                    AffectedChecker.findNonAffectedClasses(basedir, options, affectedClasses,
                        classPath, this::urlToRead, debugLog));
            } finally {
                FileUtil.closeAndIgnoreExceptions(classPath);
            }
            // Only affected: a gone class's own file is missing.
            affectedClasses.removeIf(name -> !isInTestOutput(project, name));

            // Do not exclude recently failing tests if appropriate
            // argument is provided.
            if (getForcefailing() && !nonAffectedClasses.isEmpty()) {
                List<String> recentlyFailingClasses = AffectedChecker.findRecentlyFailingClasses(basedir, options);
                for (String failing : recentlyFailingClasses) {
                    if (nonAffectedClasses.remove(failing)) {
                        forcedClasses.add(failing);
                    }
                }
            }
        } else if (isOn(Config.X_ENABLED_N)) {
            // The build's one warning: test JVMs then turn off silently.
            new Storer(Config.createRootDir(parentdir)).turnOffIfUnusable();
        }
        reportSelection(affectedClasses, forcedClasses, nonAffectedClasses);
        return nonAffectedClasses;
    }

    /** Opens the module's test class path; null without a database. */
    private URLClassLoader openTestClassPath() throws MojoExecutionException {
        if (new Storer(Config.createRootDir(parentdir)).isEmpty()) {
            return null;
        }
        DependencyResolutionResult result;
        try {
            // requiresDependencyResolution would fail a build that works.
            result = dependenciesResolver.resolve(
                    new DefaultDependencyResolutionRequest(project, session.getRepositorySession()));
        } catch (DependencyResolutionException ex) {
            result = ex.getResult();
            getLog().warn("Cocounit cannot resolve every dependency of " + project.getArtifactId()
                    + ", so the test classes that use a missing one count as affected. For a module of this build,"
                    + " build it in the same command: mvn test-compile cocounit:predict, or mvn package when"
                    + " it is not a jar. Cause: " + ex.getMessage());
        }
        try {
            List<URL> elements = new ArrayList<URL>();
            elements.add(new File(project.getBuild().getTestOutputDirectory()).toURI().toURL());
            elements.add(new File(project.getBuild().getOutputDirectory()).toURI().toURL());
            for (Dependency dependency : result.getResolvedDependencies()) {
                elements.add(dependency.getArtifact().getFile().toURI().toURL());
            }
            // The JDK's own loader, without Maven's classes.
            return new URLClassLoader(elements.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
        } catch (MalformedURLException ex) {
            throw new MojoExecutionException("Cocounit cannot open the test class path of "
                    + project.getArtifactId(), ex);
        }
    }

    /** Before "package", a jar of the build directory is the previous build's. */
    private String urlToRead(String recordedURL) {
        int archiveEnd = recordedURL.indexOf("!/");
        if (!recordedURL.startsWith("jar:file:") || archiveEnd < 0) {
            return recordedURL;
        }
        try {
            // Decoded paths: URL encoders differ, e.g. on "=".
            File archive = new File(URI.create(recordedURL.substring("jar:".length(), archiveEnd)));
            if (!archive.toPath().startsWith(new File(project.getBuild().getDirectory()).toPath())) {
                return recordedURL;
            }
        } catch (IllegalArgumentException ex) {
            // In doubt, never trust the jar: at worst, more tests run.
        }
        // No existence check: a deleted class must affect its tests.
        return new File(project.getBuild().getOutputDirectory()).toURI() + recordedURL.substring(archiveEnd + "!/".length());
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
        if (getForceall()) {
            getLog().info("Cocounit: all tests are run (forceall or x.enabled=false).");
        } else if (affectedClasses.isEmpty() && forcedClasses.isEmpty() && nonAffectedClasses.isEmpty()) {
            // A file selects nothing when its Storer turned off or none of its classes remain.
            Storer storer = new Storer(Config.createRootDir(parentdir));
            getLog().info(storer.isEmpty() || storer.holdsOnlyConstants()
                    ? "Cocounit: no dependencies collected yet, all tests are run."
                    : "Cocounit: no usable dependencies, all tests are run.");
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
    protected static List<String> toBinaryNames(List<String> excludes) {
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
    private void addJavaAgent(Config.AgentMode junitMode, String surefireVersion) throws MojoExecutionException {
        try {
            URL agentJarURL = Types.extractJarURL(CocounitAgent.class);
            if (agentJarURL == null) {
                throw new MojoExecutionException("Unable to locate Cocounit agent");
            }
            Properties properties = project.getProperties();
            String oldValue = properties.getProperty(ARG_LINE_PARAM_NAME);
            properties.setProperty(ARG_LINE_PARAM_NAME,
                AbstractMojoInterceptor.javaAgentArgument(agentJarURL, junitMode, surefireVersion) + getOptions() +
                " " + (oldValue == null ? "" : oldValue));
        } catch (IOException ex) {
            throw new MojoExecutionException("Unable to set path to agent", ex);
        } catch (URISyntaxException ex) {
            throw new MojoExecutionException("Unable to set path to agent", ex);
        }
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
