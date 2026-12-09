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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Driver;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.util.Types;

public class StorerIT {

    @TempDir
    File folder;

    @Test
    public void sharedDependenciesTakeLessSpaceThanFlatFiles() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer storer = new Storer(rootDir);
        Set<RegData> dependencies = createDependencies(500);

        int flatFilesSize = 0;
        for (int i = 0; i < 50; i++) {
            storer.save("p.Test" + i, "", dependencies);
            for (RegData dependency : dependencies) {
                flatFilesSize += (dependency.getURLExternalForm() + " _ " + dependency.getHash() + "\n").length();
            }
        }

        Assertions.assertEquals(500, storer.load("p.Test49", "").size());
        long databaseSize = new File(folder, "cocounit.mv.db").length();
        Assertions.assertTrue(databaseSize < flatFilesSize, databaseSize + " >= " + flatFilesSize);
    }

    @Test
    public void concurrentSavesKeepEveryDependency() throws Exception {
        final File rootDir = Config.createRootDir(folder);
        final Set<RegData> dependencies = createDependencies(10);
        final List<Throwable> failures = new ArrayList<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < 8; i++) {
            final int writer = i;
            Thread thread = new Thread() {
                @Override
                public void run() {
                    try {
                        Storer storer = new Storer(rootDir);
                        for (int j = 0; j < 20; j++) {
                            storer.save("p.Writer" + writer + "Test" + j, "", dependencies);
                        }
                        storer.save("p.CommonTest", "", dependencies);
                    } catch (Throwable t) {
                        synchronized (failures) {
                            failures.add(t);
                        }
                    }
                }
            };
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }

        Assertions.assertEquals(new ArrayList<Throwable>(), failures);
        Storer storer = new Storer(rootDir);
        Assertions.assertEquals(10, storer.load("p.CommonTest", "").size());
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 20; j++) {
                Assertions.assertEquals(10, storer.load("p.Writer" + i + "Test" + j, "").size());
            }
        }
    }

    @Test
    public void aSharedDependencyIsReadOnce() throws Exception {
        File file = new File(folder, "shared.txt");
        Files.write(file.toPath(), new byte[] { 1 });
        String[] externalForms = { file.toURI().toURL().toExternalForm() };
        Storer storer = new Storer(Config.createRootDir(folder));
        DependencyAnalyzer saver = new DependencyAnalyzer(Config.createHasher(), storer);
        saver.saveTestDependencies("p.ATest", "", externalForms);
        saver.saveTestDependencies("p.BTest", "", externalForms);

        DependencyAnalyzer analyzer = new DependencyAnalyzer(Config.createHasher(), storer);
        Assertions.assertFalse(analyzer.isTestAffected("p.ATest", ""));
        Files.write(file.toPath(), new byte[] { 2 });

        Assertions.assertFalse(analyzer.isTestAffected("p.BTest", ""));
        Assertions.assertTrue(new DependencyAnalyzer(Config.createHasher(), storer).isTestAffected("p.BTest", ""));
    }

    @Test
    public void onlyAChangedOutcomeIsWritten() throws Exception {
        File rootDir = Config.createRootDir(folder);
        Storer storer = new Storer(rootDir);

        storer.saveOutcome("p.ATest", false);
        Assertions.assertFalse(new File(folder, "cocounit.mv.db").exists());

        storer.saveOutcome("p.ATest", true);
        Assertions.assertEquals(Arrays.asList("p.ATest"), storer.loadFailingClasses());

        storer.saveOutcome("p.ATest", false);
        Assertions.assertEquals(new ArrayList<String>(), storer.loadFailingClasses());
    }

    @Test
    public void aSaveOutlivesTheJvmThatServedIt() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        CountDownLatch reached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Set<RegData> dependencies = blockingDependencies(reached, release);
        PrintStream err = System.err;
        ByteArrayOutputStream warnings = new ByteArrayOutputStream();
        System.setErr(new PrintStream(warnings, true));
        Thread saver = new Thread(() -> storer.save("p.ATest", "", dependencies));
        try (Connection server = openAsAnotherJvm(";AUTO_SERVER=TRUE")) {
            saver.start();
            Assertions.assertTrue(reached.await(30, TimeUnit.SECONDS), "the save never started");
            server.createStatement().execute("SHUTDOWN");
        } finally {
            release.countDown();
            saver.join();
            System.setErr(err);
        }

        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
        Assertions.assertEquals(10, new Storer(Config.createRootDir(folder)).load("p.ATest", "").size());
    }

    @Test
    public void aSaveWaitsForAJvmStillOpeningTheFile() throws Exception {
        Storer storer = new Storer(Config.createRootDir(folder));
        Set<RegData> dependencies = createDependencies(10);
        PrintStream err = System.err;
        ByteArrayOutputStream warnings = new ByteArrayOutputStream();
        System.setErr(new PrintStream(warnings, true));
        Thread saver = new Thread(() -> storer.save("p.ATest", "", dependencies));
        // Lock-file timing exception: see docs/testing.md.
        try (Connection opening = openAsAnotherJvm(";FILE_LOCK=FILE")) {
            Assertions.assertTrue(new File(folder, "cocounit.lock.db")
                    .setLastModified(System.currentTimeMillis() - 60000));
            saver.start();
            Thread.sleep(3000);
        } finally {
            saver.join();
            System.setErr(err);
        }

        Assertions.assertFalse(warnings.toString().contains("WARNING: Cocounit"), warnings.toString());
        Assertions.assertEquals(10, new Storer(Config.createRootDir(folder)).load("p.ATest", "").size());
    }

    @Test
    public void theSaveServerRefusesOtherMachines() throws Exception {
        List<InetAddress> otherAddresses = new ArrayList<InetAddress>();
        for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!networkInterface.isUp()) {
                continue;
            }
            for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                if (!address.isLoopbackAddress()) {
                    otherAddresses.add(address);
                }
            }
        }
        Assumptions.assumeFalse(otherAddresses.isEmpty(), "no network address");
        Storer storer = new Storer(Config.createRootDir(folder));
        CountDownLatch reached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Set<RegData> dependencies = blockingDependencies(reached, release);
        Thread saver = new Thread(() -> storer.save("p.ATest", "", dependencies));
        saver.start();
        Assertions.assertTrue(reached.await(30, TimeUnit.SECONDS), "the save never started");
        try {
            Properties lock = new Properties();
            try (InputStream input = new FileInputStream(new File(folder, "cocounit.lock.db"))) {
                lock.load(input);
            }
            String server = lock.getProperty("server");
            int colon = server.lastIndexOf(':');
            Assertions.assertTrue(InetAddress.getByName(server.substring(0, colon)).isLoopbackAddress(), server);
            int port = Integer.parseInt(server.substring(colon + 1));
            for (InetAddress address : otherAddresses) {
                Assertions.assertThrows(ConnectException.class, () -> new Socket(address, port).close(),
                        address.toString());
            }
        } finally {
            release.countDown();
            saver.join();
        }
    }

    /** Ten dependencies whose first iteration waits for the release. */
    private Set<RegData> blockingDependencies(CountDownLatch reached, CountDownLatch release) throws Exception {
        Set<RegData> dependencies = createDependencies(10);
        return new AbstractSet<RegData>() {
            @Override
            public Iterator<RegData> iterator() {
                reached.countDown();
                try {
                    release.await();
                } catch (InterruptedException ex) {
                    throw new IllegalStateException(ex);
                }
                return dependencies.iterator();
            }

            @Override
            public int size() {
                return dependencies.size();
            }
        };
    }

    /** Opens the database as another JVM, through another class loader. */
    private Connection openAsAnotherJvm(String settings) throws Exception {
        URL h2 = new URL(Types.getResource(Storer.class), "../h2/");
        ClassLoader loader = new URLClassLoader(new URL[] { h2 }, Driver.class.getClassLoader());
        String bindAddress = System.setProperty("h2.bindAddress", "127.0.0.1");
        try {
            Class.forName("org.h2.engine.SysProperties", true, loader);
        } finally {
            if (bindAddress == null) {
                System.clearProperty("h2.bindAddress");
            } else {
                System.setProperty("h2.bindAddress", bindAddress);
            }
        }
        return (Connection) Class.forName("org.h2.jdbc.JdbcConnection", true, loader)
                .getConstructor(String.class, Properties.class, String.class, Object.class, boolean.class)
                .newInstance("jdbc:h2:file:" + new File(folder, "cocounit") + settings, new Properties(), "", "", false);
    }

    private Set<RegData> createDependencies(int count) throws Exception {
        String directory = folder.toURI().toString();
        Set<RegData> dependencies = new HashSet<RegData>();
        for (int i = 0; i < count; i++) {
            dependencies.add(new RegData(directory + "target/classes/p/Dependency" + i + ".class", "123456789" + i));
        }
        return dependencies;
    }
}
