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
import java.io.FileOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.jar.JarOutputStream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import pro.cyberyon.cocounit.Config;

/**
 * A build computes each content once, never trusting size or date.
 */
public class BuildChecksumsIT {

    @TempDir
    File folder;

    @BeforeEach
    public void forget() {
        Hasher.forgetBuildChecksums();
    }

    @Test
    public void aFileRewrittenWithTheSameSizeAndDateIsReadAgain() throws Exception {
        byte[] first = classWithField("a");
        byte[] second = classWithField("b");
        File directory = new File(folder, "classes/p/A.class");
        Files.createDirectories(directory.getParentFile().toPath());
        Files.write(directory.toPath(), first);
        File jar = new File(folder, "a.jar");
        writeJar(jar, first);

        assertReadAgain(directory, directory.toURI().toURL().toExternalForm(),
                () -> Files.write(directory.toPath(), second));
        assertReadAgain(jar, "jar:" + jar.toURI().toURL().toExternalForm() + "!/p/A.class",
                () -> {
                    writeJar(jar, second);
                    return null;
                });
    }

    @Test
    public void aFileMissingAtOneSelectionIsReadAtTheNext() throws Exception {
        File file = new File(folder, "later/p/A.class");
        Files.createDirectories(file.getParentFile().toPath());
        String externalForm = file.toURI().toURL().toExternalForm();

        String missing = newHasher().hashURL(externalForm);
        Files.write(file.toPath(), classWithField("a"));
        String present = newHasher().hashURL(externalForm);
        Files.delete(file.toPath());
        String deleted = newHasher().hashURL(externalForm);

        Assertions.assertNotEquals(missing, present);
        Assertions.assertEquals(missing, deleted);
    }

    @Test
    public void eachClassPathGivesItsOwnResult() throws Exception {
        byte[] first = classWithField("a");
        File directory = new File(folder, "classes/p/A.class");
        Files.createDirectories(directory.getParentFile().toPath());
        Files.write(directory.toPath(), first);
        File jar = new File(folder, "a.jar");
        writeJar(jar, first);
        File other = new File(folder, "k.jar");
        writeJar(other, classWithField("b"));
        String inJar = "jar:" + jar.toURI().toURL().toExternalForm() + "!/p/A.class";
        String inDirectory = directory.toURI().toURL().toExternalForm();

        Assertions.assertTrue(hashOn(new URL[0], inJar).startsWith("missing:"));
        Assertions.assertTrue(hashOn(new URL[] { other.toURI().toURL() }, inJar).startsWith("elsewhere:"));
        String same = hashOn(new URL[] { jar.toURI().toURL() }, inJar);
        Assertions.assertFalse(same.startsWith("missing:") || same.startsWith("elsewhere:"), same);
        String sameFile = hashOn(new URL[] { directory.getParentFile().getParentFile().toURI().toURL() }, inDirectory);
        Assertions.assertFalse(sameFile.startsWith("missing:") || sameFile.startsWith("elsewhere:"), sameFile);
    }

    @Test
    public void eachChecksumOptionGetsTheChecksumItGetsAlone() throws Exception {
        File file = new File(folder, "classes/p/A.class");
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), classWithField("a"));
        String externalForm = file.toURI().toURL().toExternalForm();
        Properties[] sets = { options("CRC32", "true", ""), options("MD5", "true", ""),
                options("CRC32", "false", ""), options("CRC32", "true", "x") };

        String[] together = new String[sets.length];
        for (int i = 0; i < sets.length; i++) {
            together[i] = Config.createHasher(sets[i], null).hashURL(externalForm);
        }
        for (int i = 0; i < sets.length; i++) {
            Hasher.forgetBuildChecksums();
            Assertions.assertEquals(Config.createHasher(sets[i], null).hashURL(externalForm), together[i]);
        }
    }

    private static Properties options(String algorithm, String withoutDebugInfo, String nio) {
        Properties options = new Properties();
        options.setProperty("hash.algorithm", algorithm);
        options.setProperty("hash.without.debuginfo", withoutDebugInfo);
        options.setProperty("dependencies.nio", nio);
        return options;
    }

    private static String hashOn(URL[] classPath, String externalForm) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(classPath, null)) {
            Hasher hasher = new Hasher(Hasher.Algorithm.CRC32, true, "", loader);
            try {
                return hasher.hashURL(externalForm);
            } finally {
                hasher.closeJars();
            }
        }
    }

    private static void assertReadAgain(File file, String externalForm, Callable<?> rewrite) throws Exception {
        Hasher first = newHasher();
        Hasher second = newHasher();
        String checksum = first.hashURL(externalForm);
        Assertions.assertEquals(checksum, second.hashURL(externalForm));
        assertStartsWith("checksums computed: 0 ", second.describeChecksums());
        first.closeJars();
        second.closeJars();

        long length = file.length();
        long lastModified = file.lastModified();
        rewrite.call();
        Assertions.assertTrue(file.setLastModified(lastModified));
        Assertions.assertEquals(length, file.length());
        Assertions.assertEquals(lastModified, file.lastModified());

        Hasher third = newHasher();
        Assertions.assertNotEquals(checksum, third.hashURL(externalForm));
        assertStartsWith("checksums computed: 1 ", third.describeChecksums());
        third.closeJars();
    }

    private static Hasher newHasher() {
        return new Hasher(Hasher.Algorithm.CRC32, true, "", null);
    }

    private static byte[] classWithField(String name) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "p/A", null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC, name, "I", null, null).visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    // STORED: the jar's size does not depend on the content.
    private static void writeJar(File jar, byte[] content) throws Exception {
        CRC32 crc = new CRC32();
        crc.update(content);
        ZipEntry entry = new ZipEntry("p/A.class");
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(content.length);
        entry.setCrc(crc.getValue());
        entry.setTime(0);
        try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar))) {
            out.putNextEntry(entry);
            out.write(content);
            out.closeEntry();
        }
    }

    private static void assertStartsWith(String prefix, String actual) {
        Assertions.assertTrue(actual.startsWith(prefix), actual);
    }
}
