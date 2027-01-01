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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

/**
 * Only the constants the module's sources still give are read.
 */
public class ConstantReaderIT {

    private static final int STATIC_FINAL = Opcodes.ACC_STATIC | Opcodes.ACC_FINAL;

    @TempDir
    File folder;

    private File output;
    private File sources;
    private File generatedSources;
    private List<String> sourceRoots;

    @BeforeEach
    public void createRoots() {
        output = new File(folder, "classes");
        sources = new File(folder, "sources");
        generatedSources = new File(folder, "generated");
        sourceRoots = Arrays.asList(sources.getPath(), generatedSources.getPath());
    }

    @Test
    public void onlyStaticFieldsWithAConstantValueAreRead() throws Exception {
        ClassWriter k = startClass("p/K", "K.java");
        k.visitNestMember("p/K$In");
        k.visitField(STATIC_FINAL, "INT", "I", null, 1).visitEnd();
        k.visitField(STATIC_FINAL, "LONG", "J", null, 1L).visitEnd();
        k.visitField(STATIC_FINAL, "TEXT", "Ljava/lang/String;", null, "a b").visitEnd();
        k.visitField(STATIC_FINAL, "NEGATIVE_ZERO", "D", null, -0.0).visitEnd();
        k.visitField(STATIC_FINAL, "FLOAT", "F", null, 8.5E9f).visitEnd();
        k.visitField(STATIC_FINAL, "COMPUTED", "I", null, null).visitEnd();
        k.visitField(Opcodes.ACC_FINAL, "instance", "I", null, 1).visitEnd();
        write(new File(output, "p/K.class"), k.toByteArray(), 2000);
        write(new File(output, "p/Text.class"), "fixture".getBytes(StandardCharsets.UTF_8), 2000);
        write(new File(sources, "p/K.java"), new byte[0], 1000);
        write(new File(sources, "p/Text.java"), new byte[0], 1000);

        Map<String, String> expected = new HashMap<String, String>();
        expected.put("p.K.INT", "I 1");
        expected.put("p.K.LONG", "J 1");
        expected.put("p.K.TEXT", "Ljava/lang/String; a b");
        // Bits: the text of a double or a float depends on the JDK.
        expected.put("p.K.NEGATIVE_ZERO", "D " + Double.doubleToLongBits(-0.0));
        expected.put("p.K.FLOAT", "F " + Float.floatToIntBits(8.5E9f));
        Assertions.assertEquals(expected, ConstantReader.read(output, sourceRoots));
        Assertions.assertEquals(Collections.emptyMap(),
                ConstantReader.read(new File(folder, "missing"), sourceRoots));
    }

    @Test
    public void aClassItsSourceNoLongerGivesHasNoConstant() throws Exception {
        write(new File(sources, "p/K.java"), new byte[0], 2000);
        writeClassWithConstant("p/K", "K.java", 3000);
        writeClassWithConstant("p/Second", "K.java", 3000);
        // K.java no longer declares it: the compiler left its file.
        writeClassWithConstant("p/K$Outdated", "K.java", 1000);
        writeClassWithConstant("p/Deleted", "Deleted.java", 3000);
        write(new File(generatedSources, "p/Generated.java"), new byte[0], 3000);
        writeClassWithConstant("p/Generated", "Generated.java", 3000);

        Map<String, String> expected = new HashMap<String, String>();
        expected.put("p.K.NAME", "I 1");
        expected.put("p.Second.NAME", "I 1");
        expected.put("p.Generated.NAME", "I 1");
        Assertions.assertEquals(expected, ConstantReader.read(output, sourceRoots));
    }

    private void writeClassWithConstant(String name, String sourceFile, int seconds) throws Exception {
        ClassWriter writer = startClass(name, sourceFile);
        writer.visitField(STATIC_FINAL, "NAME", "I", null, 1).visitEnd();
        write(new File(output, name + ".class"), writer.toByteArray(), seconds);
    }

    /** Java 11, the first with nest members. */
    private static ClassWriter startClass(String name, String sourceFile) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V11, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        writer.visitSource(sourceFile, null);
        return writer;
    }

    private static void write(File file, byte[] bytes, int seconds) throws Exception {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), bytes);
        Files.setLastModifiedTime(file.toPath(), FileTime.fromMillis(seconds * 1000L));
    }
}
