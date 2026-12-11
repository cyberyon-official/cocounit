/*
 * Copyright 2026-present Cyberyon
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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Plugin;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.data.Storer;

/**
 * Prints which classes and changes rerun the most tests.
 */
@Mojo(name = "statistics", aggregator = true)
public class StatisticsCocounitMojo extends AbstractCocounitMojo {

    private static final int MAX_NUM_OF_CLASSES = 10;

    private static final String EMPTY_TREE = "4b825dc642cb6eb9a060e54bf8d69288fbee4904";

    private static final String REPOSITORY = "jar:repository:/";

    /** Stored path, whose group is the outer class */
    private static final Pattern CLASS_PATH = Pattern.compile(
            ".*(?:!/|target/(?:test-)?classes/)([^$]+)(?:\\$.*)?\\.class");

    /** Package or top-level class in a diff line */
    private static final Pattern DECLARATION = Pattern.compile("[ +-](?:package\\s+([\\w.]+)\\s*;"
            + "|(?:(?:@[\\w.]+(?:\\(.*\\))?|public|abstract|final|sealed|non-sealed|strictfp)\\s+)*"
            + "(?:class|@?interface|enum|record)\\s+(\\w+))", Pattern.UNICODE_CHARACTER_CLASS);

    private static final Pattern INDENTED_CODE = Pattern.compile("[ +-]\\s");

    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    private MavenSession session;

    /**
     * Commit whose classes are listed.
     */
    @Parameter(property = "cocounit.commit")
    private String commit;

    /**
     * Branch whose classes are listed.
     */
    @Parameter(property = "cocounit.branch")
    private String branch;

    public void execute() throws MojoExecutionException {
        Map<String, Set<String>> testClasses = loadTestClasses();
        if (testClasses.isEmpty()) {
            return;
        }
        Map<String, Integer> numOfTestClasses = new HashMap<String, Integer>();
        testClasses.forEach((className, tests) -> numOfTestClasses.put(className, tests.size()));
        printHighest("Number of test classes that depend on a class:", numOfTestClasses);

        try {
            List<String> changedFiles = git("HEAD", "log", "--format=tformat:commit", "--name-only", "--full-history");
            Map<String, Set<String>> classes = parseClasses(git(EMPTY_TREE, "diff", "-U99999"));
            Map<String, Integer> numOfCommits = new HashMap<String, Integer>();
            Set<String> commitClasses = new TreeSet<String>();
            for (String line : changedFiles) {
                if (line.equals("commit")) {
                    commitClasses.clear();
                }
                for (String className : classes.getOrDefault(line, Collections.<String>emptySet())) {
                    if (commitClasses.add(className)) {
                        numOfCommits.merge(className, 1, Integer::sum);
                    }
                }
            }
            printHighest("Number of commits that changed a class:", numOfCommits);

            testClasses.keySet().retainAll(merge(classes));
            if (commit != null) {
                printTestClasses(commit, testClasses,
                        git(commit, "log", "--format=", "-p", "-U99999", "--no-walk", "-m", "--first-parent"));
            }
            if (branch != null) {
                printTestClasses(branch, testClasses,
                        git("origin/HEAD.." + branch, "log", "--format=", "-p", "-U99999", "--full-history"));
            }
        } catch (IOException ex) {
            String remedy = ex.getMessage().contains("origin/HEAD")
                    ? " If origin/HEAD is missing, run: git remote set-head origin --auto" : "";
            getLog().warn("Cocounit cannot read Git, so the lists of changed classes not printed above are missing: "
                    + ex.getMessage() + ". Check that Git is installed, that the project is in a Git repository"
                    + " and that the commit or branch exists." + remedy);
        } catch (InterruptedException ex) {
            throw new MojoExecutionException("Interrupted while Git was running", ex);
        }
    }

    // INTERNAL

    private Map<String, Set<String>> loadTestClasses() throws MojoExecutionException {
        // This goal can warn: its build end re-arms it.
        DynamicSelectCocounitMojo.releaseAtSessionEnd(session.getRequest());
        List<String> moduleJars = new ArrayList<String>();
        for (MavenProject module : session.getAllProjects()) {
            moduleJars.add(REPOSITORY + module.getGroupId().replace('.', '/') + "/" + module.getArtifactId() + "/");
        }
        Map<String, Set<String>> testClasses = new HashMap<String, Set<String>>();
        boolean isAnyOff = false;
        for (MavenProject module : session.getAllProjects()) {
            Storer storer = new Storer(Config.createRootDir(findParentdir(module)));
            storer.loadTestClassesByDependency().forEach((path, tests) -> {
                tests.removeIf(test -> !isInTestOutput(module, test));
                Matcher matcher = CLASS_PATH.matcher(path);
                if (!tests.isEmpty() && matcher.matches()
                        && (!path.startsWith(REPOSITORY) || moduleJars.stream().anyMatch(path::startsWith))) {
                    testClasses.computeIfAbsent(matcher.group(1).replace('/', '.'), name -> new TreeSet<String>())
                            .addAll(tests);
                }
            });
            isAnyOff |= storer.isOff();
        }
        // An off Storer has warned: never claim nothing is recorded.
        if (testClasses.isEmpty() && !isAnyOff) {
            getLog().warn("Cocounit has no recorded dependencies: run the tests first.");
        }
        return testClasses;
    }

    /** {@link #parentdir} is the root project's only. */
    private File findParentdir(MavenProject module) throws MojoExecutionException {
        Plugin plugin = module.getPlugin(COCOUNIT_PLUGIN_KEY);
        String value = plugin == null ? null : extractParamValue(plugin, "parentdir");
        if (value == null) {
            value = session.getUserProperties().getProperty("cocounit.parentdir",
                    module.getProperties().getProperty("cocounit.parentdir", ""));
        }
        return module.getBasedir().toPath().resolve(value).toFile();
    }

    private void printHighest(String title, Map<String, Integer> counts) {
        getLog().info(title);
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX_NUM_OF_CLASSES)
                .forEach(count -> getLog().info(count.getValue() + " " + count.getKey()));
    }

    private void printTestClasses(String revision, Map<String, Set<String>> testClasses, List<String> diff) {
        getLog().info("Test classes that depend on the classes changed by " + revision + ":");
        for (String className : merge(parseClasses(diff))) {
            Set<String> tests = testClasses.getOrDefault(className, Collections.singleton("none"));
            getLog().info(className + ": " + String.join(", ", tests));
        }
    }

    private static Set<String> merge(Map<String, Set<String>> classes) {
        return classes.values().stream().flatMap(Set::stream).collect(Collectors.toCollection(TreeSet::new));
    }

    /** Returns the classes of each file, removed ones included. */
    private static Map<String, Set<String>> parseClasses(List<String> diff) {
        Map<String, Set<String>> classes = new HashMap<String, Set<String>>();
        String file = "";
        String packagePrefix = "";
        for (String line : diff) {
            Matcher matcher = DECLARATION.matcher(line);
            if (line.startsWith("diff ")) {
                packagePrefix = "";
            } else if (line.startsWith("+++ ")) {
                // Git adds a tab to names with spaces.
                file = line.substring("+++ ".length()).trim();
            } else if (matcher.lookingAt()) {
                if (matcher.group(1) != null) {
                    packagePrefix = matcher.group(1) + ".";
                } else {
                    classes.computeIfAbsent(file, name -> new TreeSet<String>()).add(packagePrefix + matcher.group(2));
                }
            }
        }
        return classes;
    }

    /** Returns what Git prints, without indented code. */
    private List<String> git(String revision, String... options) throws IOException, InterruptedException {
        // Line ending warnings would mix with the output.
        // log.showRoot=false would hide the first commit's changes.
        List<String> command = new ArrayList<String>(Arrays.asList(
                "git", "-c", "core.safecrlf=false", "-c", "log.showRoot=true"));
        command.addAll(Arrays.asList(options));
        command.addAll(Arrays.asList("--no-renames", "--relative", "--no-prefix", "--no-ext-diff", "--no-color",
                "--end-of-options", revision, "--", "*.java"));
        Process process = new ProcessBuilder(command).directory(basedir).redirectErrorStream(true).start();
        List<String> lines;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            lines = reader.lines().filter(line -> !INDENTED_CODE.matcher(line).lookingAt()).collect(Collectors.toList());
        }
        if (process.waitFor() != 0) {
            throw new IOException(String.join(" ", lines));
        }
        return lines;
    }
}
