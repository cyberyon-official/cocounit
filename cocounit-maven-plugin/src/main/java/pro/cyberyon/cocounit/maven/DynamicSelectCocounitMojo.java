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

import org.apache.maven.execution.AbstractExecutionListener;
import org.apache.maven.execution.ExecutionListener;
import org.apache.maven.execution.MavenExecutionRequest;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.agent.AgentLoader;
import pro.cyberyon.cocounit.agent.CocounitAgent;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.hash.ConstantReader;
import pro.cyberyon.cocounit.hash.Hasher;

/**
 * Implements selection process and integrates with Surefire.  This
 * mojo does not require any changes in configuration to any plugin
 * used during the build.  The goal implemented here is an alternative
 * to using "select" and "restore" goals, which require some changes
 * to Surefire configuration.
 */
@Mojo(name = "select", defaultPhase = LifecyclePhase.PROCESS_TEST_CLASSES)
public class DynamicSelectCocounitMojo extends StaticSelectCocounitMojo {

    /**
     * The compiler's own property, read to warn on changed-sources-only recompiles.
     * Set in Cocounit's configuration, it changes only the warnings, not the compiler.
     */
    @Parameter(property = "maven.compiler.useIncrementalCompilation", defaultValue = "true")
    private String useIncrementalCompilation;

    /** The build's own property: it leaves the test classes missing or outdated. */
    @Parameter(property = "maven.test.skip", defaultValue = "false")
    private boolean mavenTestSkip;

    private boolean compilesChangedSourcesOnly;

    public void execute() throws MojoExecutionException {
        if (getSkipme()) {
            getLog().info("Cocounit is skipped.");
            return;
        }
        if (getSkipTests()) {
            getLog().info("Tests are skipped.");
            return;
        }
        Plugin compiler = lookupPlugin("org.apache.maven.plugins:maven-compiler-plugin");
        if (compiler != null && !"pom".equals(project.getPackaging())) {
            PluginExecution compile = compiler.getExecutionsAsMap().get("default-compile");
            String configured = compile == null ? null : extractParamValue(compile, "useIncrementalCompilation");
            if (configured == null) {
                configured = extractParamValue(compiler, "useIncrementalCompilation");
            }
            String value = configured != null ? configured : useIncrementalCompilation;
            compilesChangedSourcesOnly = "false".equalsIgnoreCase(value.trim());
            if (compilesChangedSourcesOnly) {
                getLog().warn("useIncrementalCompilation is false: maven-compiler-plugin recompiles only the"
                        + " changed sources. The dependents of a changed class (inlined constants, changed"
                        + " signatures, across modules) may keep stale bytecode, so Cocounit may skip their"
                        + " tests. Run mvn clean after such a change to restore them, or drop the setting"
                        + " to recompile the whole module.");
            }
        }

        if (isRestoreGoalPresent()) {
            super.execute();
        } else {
            executeThis();
        }
    }

    /** Releases the build's files, warnings and checksums: mvnd outlives it. */
    static void releaseAtSessionEnd(MavenExecutionRequest request) {
        ExecutionListener previous = request.getExecutionListener();
        ExecutionListener delegate = previous == null ? new AbstractExecutionListener() : previous;
        request.setExecutionListener((ExecutionListener) Proxy.newProxyInstance(
                DynamicSelectCocounitMojo.class.getClassLoader(), new Class<?>[] { ExecutionListener.class },
                (proxy, method, arguments) -> {
                    try {
                        return method.invoke(delegate, arguments);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    } finally {
                        if (method.getName().equals("sessionEnded")) {
                            Hasher.forgetBuildChecksums();
                            Storer.release();
                        }
                    }
                }));
    }

    // INTERNAL

    /**
     * Implements 'select' that does not require changes to any
     * existing plugin in configuration file(s).
     */
    private void executeThis() throws MojoExecutionException {
        // Try to attach agent that will modify Surefire.
        if (AgentLoader.loadCocounitAgent()) {
            // Prepare initial list of options and set property.
            System.setProperty(AbstractMojoInterceptor.internalProperty(AbstractMojoInterceptor.ARGLINE_INTERNAL_PROP, basedir), getOptions());
            // Find non affected classes and set property.
            List<String> nonAffectedClasses = computeNonAffectedClasses();
            System.setProperty(AbstractMojoInterceptor.internalProperty(AbstractMojoInterceptor.EXCLUDES_INTERNAL_PROP, basedir), Arrays.toString(nonAffectedClasses.toArray(new String[0])));
        } else {
            throw new MojoExecutionException("Cocounit cannot attach to the JVM, please specify Cocounit 'restore' explicitly.");
        }
    }

    @Override
    protected List<String> computeNonAffectedClasses() throws MojoExecutionException {
        // The selection first: it repairs a damaged file.
        List<String> nonAffectedClasses = super.computeNonAffectedClasses();
        Map<String, String> constants = compilesChangedSourcesOnly && !mavenTestSkip && isOn(Config.X_ENABLED_N)
                ? readConstants() : null;
        holdDatabase(nonAffectedClasses, constants != null && !constants.isEmpty());
        if (constants != null) {
            warnOfChangedConstants(constants);
        }
        return nonAffectedClasses;
    }

    /** Serves the file to the test JVMs. Without tests or constants, creates none. */
    private void holdDatabase(List<String> nonAffectedClasses, boolean hasConstants) {
        if (!isOn(Config.X_ENABLED_N)
                || !hasConstants && !new File(project.getBuild().getTestOutputDirectory()).exists()) {
            return;
        }
        Storer storer = new Storer(Config.createRootDir(parentdir));
        Properties options = Config.unpackOptions(getOptions());
        if (Config.isRecordingDeferred(options)) {
            storer.hold(options.getProperty(Config.BUILD_N), toBinaryNames(nonAffectedClasses));
        } else {
            storer.hold();
        }
    }

    /** Null after a failed scan; empty when no constant remains. */
    private Map<String, String> readConstants() {
        try {
            Map<String, String> constants = ConstantReader.read(
                    new File(project.getBuild().getOutputDirectory()), project.getCompileSourceRoots());
            constants.putAll(ConstantReader.read(
                    new File(project.getBuild().getTestOutputDirectory()), project.getTestCompileSourceRoots()));
            return constants;
        } catch (IOException ex) {
            getLog().debug("Cocounit cannot read the constants of " + project.getArtifactId()
                    + ", so it compares none in this build.", ex);
            return null;
        }
    }

    private void warnOfChangedConstants(Map<String, String> constants) {
        List<String> names = new Storer(Config.createRootDir(parentdir)).replaceConstants(constants);
        if (!names.isEmpty()) {
            getLog().warn("Constants changed or removed since the last build with this setting: "
                    + String.join(", ", names) + ". The compiler recompiles only the changed sources, so the"
                    + " classes that use these constants may still hold the old value: their tests may be"
                    + " skipped or may test the old value. Run mvn clean to recompile them.");
        }
    }
}
