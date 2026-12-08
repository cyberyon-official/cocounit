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

package pro.cyberyon.cocounit.it;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Names;

public class StatisticsMojoIT extends AbstractSurefireIT {

    private static final String STATISTICS =
            "pro.cyberyon.cocounit:cocounit-maven-plugin:" + Names.TOOL_VERSION + ":statistics";

    private static final String SHARED = "library/src/main/java/p/Shared.java";

    private static final String TESTS = "application/src/test/java/p/";

    /** On Unix, Cocounit records nothing under /tmp. The pom's argLine keeps it under target. */
    @TempDir
    Path folder;

    @BeforeEach
    public void copyProject() throws Exception {
        Assertions.assertTrue(folder.startsWith(Paths.get("target").toAbsolutePath()), folder.toString());
        Path sample = getTestDir("database").toPath();
        try (Stream<Path> paths = Files.walk(sample)) {
            for (Path path : paths.collect(Collectors.toList())) {
                String name = sample.relativize(path).toString();
                if (Files.isRegularFile(path) && !name.contains(".cocounit") && !name.contains("target")) {
                    write(name, new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
                }
            }
        }
    }

    @Test
    public void theMostCostlyClassesComeFirst() throws Exception {
        write(TESTS + "CTest.java", read(TESTS + "ATest.java").replace("ATest", "CTest"));
        Assertions.assertEquals(4, getNumOfTests(maven("", "test")));
        git("init", "-q", "-b", "main");
        commit("application");
        git("config", "log.showRoot", "false");
        write("application/Shared.java", read(SHARED));
        git("add", "application/Shared.java");
        for (int i = 0; i < 3; i++) {
            write(SHARED, read(SHARED) + "\n");
            commit(SHARED);
        }
        Path database = path("application/.cocounit/cocounit.db");
        byte[] recorded = Files.readAllBytes(database);

        List<String> classes = statistics("-Dcocounit.commit=main~3");

        List<String> expected = Arrays.asList(
                "3 p.Shared", "1 p.ATest", "1 p.BTest", "1 p.CTest", "1 p.DriverTest");
        Assertions.assertEquals(expected, classes.subList(0, 5));
        Assertions.assertEquals(expected, classes.subList(5, 10));
        Assertions.assertTrue(classes.contains("p.CTest: p.CTest"), classes.toString());
        Assertions.assertArrayEquals(recorded, Files.readAllBytes(database));
        Assertions.assertArrayEquals(new String[] { "cocounit.db" }, database.getParent().toFile().list());
        write(SHARED, read(SHARED).replace("return 1;", "return 2;"));
        Assertions.assertEquals(3, getNumOfTests(maven("", "test")));
    }

    @Test
    public void aCommitAndABranchListTheirClasses() throws Exception {
        String old = "library/src/main/java/p/Old.java";
        String cTest = TESTS + "CTest.java";
        write(SHARED, read(SHARED).replace("return 1;", "return Helper.one();")
                + "\n@Deprecated class Helper {\n    static int one() {\n        return 1;\n    }\n}\n");
        write(old, "package p;\n\npublic class Old {\n    public static int value() {\n        return 1;\n    }\n}\n");
        write(cTest, read(TESTS + "ATest.java").replace("ATest", "CTest").replace("Shared.value()", "Old.value()"));
        maven("", "package");
        git("init", "-q", "-b", "main");
        commit(cTest);
        git("add", "-A", SHARED, old);
        git("commit", "-q", "-m", "change");
        git("symbolic-ref", "refs/remotes/origin/HEAD", "refs/heads/main");
        write("README.txt", read("README.txt") + "class itself selects\n");
        commit("README.txt");
        git("checkout", "-q", "-b", "feature");
        Files.delete(path(old));
        Files.delete(path(cTest));
        git("add", "-A", old, cTest);
        git("commit", "-q", "-m", "change");

        List<String> commit = statistics("-Dcocounit.commit=main~1");
        Assertions.assertTrue(commit.contains("p.Helper: p.ATest, p.BTest"), commit.toString());
        Assertions.assertTrue(commit.contains("p.Shared: p.ATest, p.BTest"), commit.toString());
        Assertions.assertTrue(commit.contains("p.Old: none"), commit.toString());

        List<String> text = statistics("-Dcocounit.commit=main");
        Assertions.assertTrue(text.stream().noneMatch(line -> line.contains(": ")), text.toString());

        List<String> branch = statistics("-Dcocounit.branch=feature");
        Assertions.assertEquals(Arrays.asList("p.CTest: none", "p.Old: none"),
                branch.stream().filter(line -> line.contains(": ")).collect(Collectors.toList()));
        Assertions.assertTrue(branch.stream().noneMatch(line -> line.contains("itself")), branch.toString());
        // Only the first list, read from the database, has it.
        Assertions.assertEquals(1, text.stream().filter(line -> line.endsWith(" p.Old")).count(), text.toString());
    }

    @Test
    public void aModuleReadFromTheLocalRepositoryIsListed() throws Exception {
        maven("", "install", "-pl", "library", "-am");
        maven("application", "test");

        List<String> classes = statistics();

        Assertions.assertTrue(classes.contains("2 p.Shared"), classes.toString());
        Assertions.assertTrue(classes.stream().noneMatch(line -> line.contains("org.junit")), classes.toString());
    }

    @Test
    public void whatIsMissingIsSaid() throws Exception {
        String[] before = maven("", STATISTICS);
        Assertions.assertTrue(Arrays.stream(before).anyMatch(line -> line.contains("run the tests first")),
                String.join("\n", before));

        write(".git", "gitdir: none");
        maven("", "test");
        String[] withoutGit = maven("", STATISTICS);
        Assertions.assertEquals(Arrays.asList("2 p.Shared", "1 p.ATest", "1 p.BTest", "1 p.DriverTest"), statistics());
        Assertions.assertTrue(Arrays.stream(withoutGit)
                .anyMatch(line -> line.matches(".*Cocounit cannot read Git, .*fatal: .*")),
                String.join("\n", withoutGit));

        Files.delete(path(".git"));
        git("init", "-q", "-b", "main");
        commit(SHARED);
        String[] option = maven("", "-Dcocounit.commit=--output=stolen", STATISTICS);
        Assertions.assertTrue(Arrays.stream(option)
                .anyMatch(line -> line.contains("WARNING") && line.contains("Cocounit cannot read Git, ")),
                String.join("\n", option));
        Assertions.assertFalse(Files.exists(path("stolen")));
    }

    // INTERNAL

    private Path path(String name) {
        return folder.resolve(name);
    }

    private String read(String name) throws IOException {
        return new String(Files.readAllBytes(path(name)), StandardCharsets.UTF_8);
    }

    private void write(String name, String content) throws IOException {
        Files.createDirectories(path(name).getParent());
        Files.write(path(name), content.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns the output of a build that passes. */
    private String[] maven(String directory, String... arguments) {
        MavenCmd maven = new MavenCmd(path(directory).toFile(), new MavenCmd.Phase[0], arguments);
        maven.execute();
        Assertions.assertEquals(0, maven.getExitStatus(), String.join("\n", maven.getOutput()));
        return maven.getOutput();
    }

    /** Returns the lines of the statistics that name a class. */
    private List<String> statistics(String... options) {
        List<String> arguments = new ArrayList<String>(Arrays.asList(options));
        arguments.add(STATISTICS);
        return Arrays.stream(maven("", arguments.toArray(new String[0])))
                .filter(line -> line.matches("\\[INFO\\] (\\d+ [\\w.]+|[\\w.]+: .*)"))
                .map(line -> line.substring("[INFO] ".length()))
                .collect(Collectors.toList());
    }

    private void commit(String path) throws Exception {
        git("add", "-A", path);
        git("commit", "-q", "-m", "change");
    }

    private void git(String... arguments) throws Exception {
        List<String> command = new ArrayList<String>(Arrays.asList(
                "git", "-c", "user.name=test", "-c", "user.email=test@example.com", "-c", "commit.gpgsign=false"));
        command.addAll(Arrays.asList(arguments));
        Process process = new ProcessBuilder(command).directory(folder.toFile()).inheritIO().start();
        Assertions.assertEquals(0, process.waitFor(), command.toString());
    }
}
