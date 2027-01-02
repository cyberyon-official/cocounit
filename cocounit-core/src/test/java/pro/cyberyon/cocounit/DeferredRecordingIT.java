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

package pro.cyberyon.cocounit;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledForJreRange;
import org.junit.jupiter.api.condition.JRE;

import pro.cyberyon.cocounit.data.RegData;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.util.FileUtil;

/**
 * Deferred recording without Maven: no other JVM holds the database.
 */
public class DeferredRecordingIT extends AbstractJUnitIT {

    private static final String SAMPLE = "deferred-recording";

    private static final String DEFERRED = "deferred.recording=true";

    @Test
    @DisabledForJreRange(min = JRE.JAVA_24, disabledReason = "no SecurityManager records the files read (JEP 486)")
    public void theWritersReadsAreNoDependency() throws Exception {
        File project = copySample("reads");
        compile(project);
        File inJar = new File(project, "InJar.class");
        try (JarOutputStream jar = new JarOutputStream(
                Files.newOutputStream(new File(project, "first.jar").toPath()))) {
            jar.putNextEntry(new JarEntry(inJar.getName()));
            jar.write(Files.readAllBytes(inJar.toPath()));
            jar.closeEntry();
        }
        Files.delete(inJar.toPath());

        runTests(project, 2, "WriterSuite", DEFERRED + ",dependencies.nio=class:jar:db:tempFile:newFile:temp");

        String first = String.join("\n", load(project, "FirstTest"));
        String second = String.join("\n", load(project, "SecondTest"));
        Assertions.assertTrue(first.contains("OnlyFirst.class") && first.contains("first.jar!/InJar.class"), first);
        Assertions.assertTrue(second.contains("SecondTest.class"), second);
        for (String ofTheWriter : Arrays.asList("FirstTest", "OnlyFirst", "first.jar", "cocounit-core",
                "cocounit.mv.db", "cocounit.lock.db")) {
            Assertions.assertFalse(second.contains(ofTheWriter), ofTheWriter + " in:\n" + second);
        }
    }

    @Test
    public void aClassTheTestJvmSkipsLosesItsState() throws Exception {
        File project = copySample("skipped");
        compile(project);
        runTests(project, 1, "RecordedTest", "");
        Set<String> recorded = load(project, "RecordedTest");
        Storer storer = new Storer(Config.createRootDir(project));
        try {
            storer.hold("b", Collections.emptyList());
        } finally {
            Storer.release();
        }
        Assertions.assertEquals(Collections.singletonMap("RecordedTest", "b"), storer.loadUnsavedBuilds());

        runTests(project, 0, "RecordedTest", DEFERRED + ",build=b");

        Assertions.assertEquals(Collections.emptyMap(), storer.loadUnsavedBuilds());
        Assertions.assertEquals(recorded, load(project, "RecordedTest"));
    }

    @Test
    public void aClassRunTwiceKeepsTheDependenciesOfBothRuns() throws Exception {
        File project = copySample("twice");
        compile(project);

        runTests(project, 2, "TwiceSuite", DEFERRED);

        assertRecorded(load(project, "TwiceTest"), "FirstRun.class", "SecondRun.class");
    }

    @Test
    public void appendedDependenciesAreTheSameAsByDefault() throws Exception {
        List<Set<String>> records = new ArrayList<Set<String>>();
        for (String options : Arrays.asList("", "," + DEFERRED)) {
            File project = copySample("append" + records.size());
            compile(project);
            runTests(project, 1, "RecordedTest", "");
            changeRecordedTest(project);

            runTests(project, 1, "RecordedTest", "dependencies.append=true" + options);

            records.add(load(project, "RecordedTest"));
        }

        assertRecorded(records.get(0), "BeforeChange.class", "AfterChange.class");
        Assertions.assertEquals(records.get(0), records.get(1));
    }

    @Test
    public void aRunThatSavesNoDependencyLeavesTheSameRecordsAsByDefault() throws Exception {
        for (String options : Arrays.asList("", "," + DEFERRED + ",build=b")) {
            File project = copySample("unsaved" + options.length());
            compile(project);
            runTests(project, 1, "RecordedTest", "");
            Set<String> recorded = load(project, "RecordedTest");
            changeRecordedTest(project);

            runTests(project, 1, "RecordedTest", "x.dependencies.save=false" + options);

            assertRecorded(recorded, "BeforeChange.class");
            Assertions.assertEquals(recorded, load(project, "RecordedTest"), options);
            Assertions.assertEquals(Collections.emptyMap(),
                    new Storer(Config.createRootDir(project)).loadUnsavedBuilds(), options);
        }
    }

    @Test
    public void systemExitKeepsEveryRecordWhenNoOtherJvmHoldsTheDatabase() throws Exception {
        File project = copySample("exit");
        compile(project);

        JUnitCmd junit = new JUnitCmd(project, classPath(), "ExitSuite", Config.AgentMode.JUNIT, DEFERRED);
        junit.execute();

        Assertions.assertEquals(3, junit.getExitStatus(), junit.getOutputAsString());
        assertRecorded(load(project, "FirstTest"), "OnlyFirst.class", "InJar.class");
        assertRecorded(load(project, "TwiceTest"), "FirstRun.class");
        assertRecorded(load(project, "RecordedTest"), "BeforeChange.class");
    }

    @Test
    public void singleModeRecordsTheSame() throws Exception {
        List<Set<String>> records = new ArrayList<Set<String>>();
        for (String options : Arrays.asList("", DEFERRED)) {
            File project = copySample("single" + records.size());
            compile(project);

            JavaCmd java = new JavaCmd(project, classPath(), "SingleMain", Config.AgentMode.SINGLEFORK, options);
            java.execute();

            Assertions.assertTrue(java.isSuccess(), java.getOutputAsString());
            records.add(load(project, Config.SINGLE_NAME_V));
        }

        assertRecorded(records.get(0), "SingleMain.class", "FirstRun.class");
        Assertions.assertEquals(records.get(0), records.get(1));
    }

    @Test
    public void aCheckWaitsForAPendingSaveAndAForcedOneReadsNothing() throws Exception {
        File project = copySample("check");
        compile(project);
        String output = runCheckMain(project, DEFERRED);
        Assertions.assertTrue(output.contains("SavedTest affected: false"), output);
        Assertions.assertFalse(output.contains("WARNING: Cocounit"), output);

        File forced = copySample("check-forced");
        compile(forced);
        // Any read of this database warns.
        Files.write(new File(forced, "cocounit.mv.db").toPath(), "not a database".getBytes(StandardCharsets.UTF_8));
        String[] aroundMarker = runCheckMain(forced, DEFERRED + ",force.all=true").split("TWO CLASSES CHECKED", -1);
        Assertions.assertEquals(2, aroundMarker.length);
        Assertions.assertFalse(aroundMarker[0].contains("WARNING: Cocounit"), aroundMarker[0]);
        Assertions.assertTrue(aroundMarker[1].contains("WARNING: Cocounit"), aroundMarker[1]);
    }

    // INTERNAL

    private static String runCheckMain(File project, String options) {
        JavaCmd java = new JavaCmd(project, classPath(), "CheckMain", Config.AgentMode.JUNIT, options);
        java.execute();
        Assertions.assertTrue(java.isSuccess(), java.getOutputAsString());
        return java.getOutputAsString();
    }

    /** Beside the sample, not in a temporary directory: the monitor drops file:/tmp/ URLs on Linux. */
    private File copySample(String name) throws Exception {
        File source = getTestDir(SAMPLE);
        File target = new File(source.getParentFile(), SAMPLE + "-" + name);
        FileUtil.deleteDirectory(target);
        Assertions.assertTrue(target.mkdir());
        for (File file : source.listFiles()) {
            Files.copy(file.toPath(), new File(target, file.getName()).toPath());
        }
        return target;
    }

    private static String[] classPath() {
        return new String[] { "../junit-4.10.jar", ".", "first.jar" };
    }

    private static void compile(File project) {
        List<String> classPath = new ArrayList<String>(Arrays.asList(classPath()));
        // SecondTest reads the database as Cocounit does.
        classPath.add(CocounitPaths.getCocounitCoreJarPath());
        String[] files = project.list((directory, name) -> name.endsWith(".java"));
        JavacCmd javac = new JavacCmd(project, classPath.toArray(new String[0]), files);
        javac.execute();
        Assertions.assertTrue(javac.isSuccess(), javac.getOutputAsString());
    }

    private static void changeRecordedTest(File project) throws Exception {
        File source = new File(project, "RecordedTest.java");
        String before = new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8);
        String after = before.replace("new BeforeChange()", "new AfterChange()");
        Assertions.assertNotEquals(before, after);
        Files.write(source.toPath(), after.getBytes(StandardCharsets.UTF_8));
        compile(project);
    }

    private void runTests(File project, int expectedNumOfTests, String testClass, String options) {
        JUnitCmd junit = new JUnitCmd(project, classPath(), testClass, Config.AgentMode.JUNIT, options);
        junit.execute();
        Assertions.assertTrue(junit.isSuccess(), junit.getOutputAsString());
        Assertions.assertEquals(expectedNumOfTests, getNumOfTests(junit.getOutput()), junit.getOutputAsString());
    }

    /** The record of a test class, the same in every copy of the sample. */
    private static Set<String> load(File project, String testClass) {
        Set<String> record = new TreeSet<String>();
        for (RegData dependency : new Storer(Config.createRootDir(project)).load(testClass, "")) {
            record.add(dependency.toString().replace(project.toURI().toString(), ""));
        }
        return record;
    }

    private static void assertRecorded(Set<String> record, String... fileNames) {
        for (String fileName : fileNames) {
            Assertions.assertTrue(record.stream().anyMatch(dependency -> dependency.startsWith(fileName)),
                    fileName + " not in " + record);
        }
    }
}
