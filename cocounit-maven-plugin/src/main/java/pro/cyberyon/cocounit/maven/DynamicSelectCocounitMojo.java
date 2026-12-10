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
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.agent.AgentLoader;
import pro.cyberyon.cocounit.agent.CocounitAgent;
import pro.cyberyon.cocounit.data.Storer;

/**
 * Implements selection process and integrates with Surefire.  This
 * mojo does not require any changes in configuration to any plugin
 * used during the build.  The goal implemented here is an alternative
 * to using "select" and "restore" goals, which require some changes
 * to Surefire configuration.
 */
@Mojo(name = "select", defaultPhase = LifecyclePhase.PROCESS_TEST_CLASSES)
public class DynamicSelectCocounitMojo extends StaticSelectCocounitMojo {

    @Parameter(defaultValue = "${session}", readonly = true)
    private MavenSession session;

    /** The compiler's own property, read to warn on whole-module recompiles. */
    @Parameter(property = "maven.compiler.useIncrementalCompilation", defaultValue = "true", readonly = true)
    private String useIncrementalCompilation;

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
            if (!"false".equalsIgnoreCase(value.trim())) {
                getLog().warn("Cocounit is designed for incremental compilation, but maven-compiler-plugin"
                        + " recompiles the whole module on any change. Set useIncrementalCompilation to false"
                        + " to recompile only the changed sources: the dependents of a changed class"
                        + " (inlined constants, changed signatures) are then not recompiled.");
            }
        }

        checkIfCocounitDirCanBeCreated();

        if (isRestoreGoalPresent()) {
            super.execute();
        } else {
            executeThis();
        }
        holdDatabase();
    }

    /** Releases the held files at build end: mvnd's JVM outlives it. */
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
                            Storer.release();
                        }
                    }
                }));
    }

    // INTERNAL

    /**
     * Checks if .cocounit directory can be created. For example, the
     * problems can happen if there is no sufficient permission.
     */
    private void checkIfCocounitDirCanBeCreated() throws MojoExecutionException {
        File cocounitDir = Config.createRootDir(parentdir);
        // If .cocounit does not exist and cannot be created, let them
        // know.  (We also remove directory if successfully created.)
        if (!cocounitDir.exists() && (!cocounitDir.mkdirs() || !cocounitDir.delete())) {
            throw new MojoExecutionException("Cannot create Cocounit directory in " + parentdir);
        }
    }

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

    /** Serves the file to the test JVMs; a module without tests gets none. */
    private void holdDatabase() {
        if (!isOn(Config.X_ENABLED_N) || !new File(project.getBuild().getTestOutputDirectory()).exists()) {
            return;
        }
        releaseAtSessionEnd(session.getRequest());
        new Storer(Config.createRootDir(parentdir)).hold();
    }
}
