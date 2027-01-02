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

package pro.cyberyon.cocounit.hash;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.Map;
import java.util.function.Supplier;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

/**
 * A checksum computed after the next test class started is the one the file had before, or matches nothing.
 */
public class DeferredChecksumsIT {

    /** Before and after this JVM started, whatever the clock. */
    private static final long LONG_AGO = 1000000000000L;
    private static final long LATER = 4000000000000L;

    @TempDir
    File folder;

    private final String javaClassPath = System.getProperty("java.class.path");
    private URLClassLoader loader;
    private Hasher calling;
    private Hasher background;

    /** The test JVM's class path: two directories, then a jar. */
    @BeforeEach
    public void setClassPath() throws Exception {
        File[] entries = { new File(folder, "first"), new File(folder, "second"), new File(folder, "lib.jar") };
        Assertions.assertTrue(entries[0].mkdir() && entries[1].mkdir());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(entries[2].toPath()))) {
            jar.putNextEntry(new ZipEntry("p/InJar.class"));
            jar.write(classWithField("InJar", "a"));
            jar.closeEntry();
        }
        Assertions.assertTrue(entries[2].setLastModified(LONG_AGO));
        URL[] urls = new URL[entries.length];
        StringBuilder classPath = new StringBuilder();
        for (int i = 0; i < entries.length; i++) {
            urls[i] = entries[i].toURI().toURL();
            classPath.append(i == 0 ? "" : File.pathSeparator).append(entries[i].getPath());
        }
        System.setProperty("java.class.path", classPath.toString());
        loader = new URLClassLoader(urls, null);
        calling = newHasher();
        background = new Hasher(calling);
    }

    @AfterEach
    public void restoreClassPath() throws Exception {
        System.setProperty("java.class.path", javaClassPath);
        calling.closeJars();
        background.closeJars();
        loader.close();
    }

    @Test
    public void aFileChangedBeforeItsChecksumIsReadNeverMatches() throws Exception {
        File rewritten = write("first/p/Rewritten.class", classWithField("Rewritten", "a"), LONG_AGO);
        File deleted = write("first/p/Deleted.class", classWithField("Deleted", "a"), LONG_AGO);
        write("first/p/Twice.class", classWithField("Twice", "a"), LONG_AGO);
        File secondCopy = write("second/p/Twice.class", classWithField("Twice", "a"), LONG_AGO);
        File missing = new File(folder, "missing.txt");
        String checksumOfMissing = newHasher().hashURL(url(missing));

        Supplier<Map<String, String>> checksums = calling.hashLater(
                new String[] { url(rewritten), url(deleted), url(secondCopy), url(missing) }, background);
        write("first/p/Rewritten.class", classWithField("Rewritten", "renamed"), LATER);
        Files.delete(deleted.toPath());
        File firstCopy = write("first/p/Twice.class", classWithField("Twice", "renamed"), LATER);
        write("missing.txt", new byte[] { 1 }, LATER);
        // Later test classes ran with the content this JVM loaded before the change.
        String[] usedLater = { url(rewritten), url(firstCopy) };
        Supplier<Map<String, String>> endedBeforeTheRead = calling.hashLater(usedLater, background);
        calling.hashURL(url(rewritten));

        Map<String, String> read = checksums.get();
        Supplier<Map<String, String>> endedAfterTheRead = calling.hashLater(usedLater, background);

        Assertions.assertEquals(checksumOfMissing, read.get(url(missing)));
        Assertions.assertAll(
                () -> assertRewritten(read, url(rewritten), url(deleted), url(secondCopy)),
                () -> assertRewritten(endedBeforeTheRead.get(), usedLater),
                () -> assertRewritten(endedAfterTheRead.get(), usedLater));
    }

    @Test
    public void anUnchangedFileGetsTheChecksumOfToday() throws Exception {
        write("first/p/Twice.class", classWithField("Twice", "a"), LONG_AGO);
        String[] externalForms = {
                url(write("first/p/InDirectory.class", classWithField("InDirectory", "a"), LONG_AGO)),
                "jar:" + url(new File(folder, "lib.jar")) + "!/p/InJar.class",
                url(write("second/p/Twice.class", classWithField("Twice", "b"), LONG_AGO)),
                url(write("elsewhere/p/Outside.class", classWithField("Outside", "a"), LONG_AGO)),
                url(write("data.txt", new byte[] { 1 }, LONG_AGO)) };
        Hasher today = newHasher();
        Map<String, String> expected = today.hashExternalForms(externalForms);
        today.closeJars();

        Assertions.assertEquals(expected, calling.hashLater(externalForms, background).get());
    }

    private static void assertRewritten(Map<String, String> checksums, String... externalForms) {
        for (String externalForm : externalForms) {
            Assertions.assertTrue(String.valueOf(checksums.get(externalForm)).startsWith("rewritten:"),
                    () -> externalForm + " in " + checksums);
        }
    }

    private Hasher newHasher() {
        return new Hasher(Hasher.Algorithm.CRC32, true, "", loader);
    }

    private File write(String path, byte[] content, long lastModified) throws Exception {
        File file = new File(folder, path);
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), content);
        Assertions.assertTrue(file.setLastModified(lastModified));
        return file;
    }

    private static String url(File file) throws Exception {
        return file.toURI().toURL().toExternalForm();
    }

    private static byte[] classWithField(String className, String fieldName) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "p/" + className, null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC, fieldName, "I", null, null).visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
