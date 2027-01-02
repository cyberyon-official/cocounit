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

package pro.cyberyon.cocounit.data;

import java.io.File;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;

public class UnsavedRecordIT {

    @TempDir
    File folder;

    private Storer storer;

    @BeforeEach
    public void createStorer() {
        storer = new Storer(Config.createRootDir(folder));
    }

    /** Also when a test fails: Windows keeps a held file. */
    @AfterEach
    public void release() {
        Storer.release();
    }

    @Test
    public void aStateIsAddedOnlyToRecordedClassesThatAreNotSkippedAndNeverReplaced() {
        storer.save("p.EarlierTest", "", dependency("1"));
        runBuild("1", Collections.emptyList());
        storer.save("p.RecordedTest", "", dependency("1"));
        storer.save("p.RecordedTest", "method", dependency("1"));
        storer.save("p.SkippedTest", "", dependency("1"));

        runBuild("2", Arrays.asList("p.SkippedTest", "p.NeverRecordedTest"));

        Map<String, String> expected = new HashMap<String, String>();
        expected.put("p.EarlierTest", "1");
        expected.put("p.RecordedTest", "2");
        Assertions.assertEquals(expected, storer.loadUnsavedBuilds());
    }

    @Test
    public void theBuildEndKeepsTheStatesWhenNothingWasSaved() {
        storer.save("p.ATest", "", dependency("1"));

        runBuild("1", Collections.emptyList());

        Assertions.assertEquals(Collections.singletonMap("p.ATest", "1"), storer.loadUnsavedBuilds());
    }

    @Test
    public void theStateGoesOnlyWithTheWholeRecord() {
        storer.save("p.ATest", "", dependency("1"));
        storer.save("p.ATest", "method", dependency("1"));
        runBuild("1", Collections.emptyList());

        new Storer(Config.createRootDir(folder)).save("p.ATest", record(dependency("2"), dependency(null)));

        Assertions.assertEquals(Collections.singletonMap("p.ATest", "1"), storer.loadUnsavedBuilds());
        assertChecksum("1");

        new Storer(Config.createRootDir(folder)).save("p.ATest", record(dependency("2"), dependency("2")));

        Assertions.assertEquals(Collections.emptyMap(), storer.loadUnsavedBuilds());
        assertChecksum("2");
    }

    private void runBuild(String build, Collection<String> skippedClasses) {
        new Storer(Config.createRootDir(folder)).hold(build, skippedClasses);
        Storer.release();
    }

    private void assertChecksum(String checksum) {
        for (String methodName : Arrays.asList("", "method")) {
            Set<RegData> saved = storer.load("p.ATest", methodName);
            Assertions.assertEquals(1, saved.size(), methodName);
            Assertions.assertEquals(checksum, saved.iterator().next().getHash(), methodName);
        }
    }

    /** The class first: its rows are written when the method's are refused. */
    private static Map<String, Set<RegData>> record(Set<RegData> ofClass, Set<RegData> ofMethod) {
        Map<String, Set<RegData>> record = new LinkedHashMap<String, Set<RegData>>();
        record.put("", ofClass);
        record.put("method", ofMethod);
        return record;
    }

    /** H2 refuses a dependency without a checksum. */
    private Set<RegData> dependency(String checksum) {
        return Collections.singleton(new RegData(folder.toURI() + "target/classes/p/A.class", checksum));
    }
}
