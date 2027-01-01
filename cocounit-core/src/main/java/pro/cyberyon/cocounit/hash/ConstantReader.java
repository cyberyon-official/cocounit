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
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

import pro.cyberyon.cocounit.agent.Instr;
import pro.cyberyon.cocounit.util.FileUtil;

/**
 * Reads the constants of a module's compiled classes.
 */
public final class ConstantReader {

    private ConstantReader() {
    }

    /** Returns each constant's name and value, as the database stores them. */
    public static Map<String, String> read(File output, List<String> sourceRoots) throws IOException {
        Map<String, String> constants = new HashMap<String, String>();
        if (!output.isDirectory()) {
            return constants;
        }
        Files.walkFileTree(output.toPath(), new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) throws IOException {
                if (path.toString().endsWith(".class")) {
                    constants.putAll(readClass(path.toFile(), sourceRoots));
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return constants;
    }

    private static Map<String, String> readClass(File classFile, List<String> sourceRoots) throws IOException {
        byte[] bytes = FileUtil.readFile(classFile);
        ConstantVisitor visitor = new ConstantVisitor();
        try {
            // SKIP_DEBUG would hide the source file's name.
            new ClassReader(bytes).accept(visitor, ClassReader.SKIP_CODE);
        } catch (RuntimeException ex) {
            // ASM refuses a stray file with various exceptions.
            return Collections.emptyMap();
        }
        return isGivenBySource(classFile, visitor.mSourcePath, sourceRoots)
                ? visitor.mConstants : Collections.<String, String>emptyMap();
    }

    /** The compiler keeps the class files of deleted sources and classes. */
    private static boolean isGivenBySource(File classFile, String sourcePath, List<String> sourceRoots) {
        if (sourcePath == null) {
            return false;
        }
        for (String root : sourceRoots) {
            File source = new File(root, sourcePath);
            if (source.isFile() && source.lastModified() <= classFile.lastModified()) {
                return true;
            }
        }
        return false;
    }

    private static final class ConstantVisitor extends ClassVisitor {

        private final Map<String, String> mConstants = new HashMap<String, String>();

        private String mInternalName;

        /** Relative to a source root; null without the SourceFile attribute. */
        private String mSourcePath;

        ConstantVisitor() {
            super(Instr.ASM_API_VERSION);
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName,
                String[] interfaces) {
            mInternalName = name;
        }

        @Override
        public void visitSource(String source, String debug) {
            if (source != null) {
                mSourcePath = mInternalName.substring(0, mInternalName.lastIndexOf('/') + 1) + source;
            }
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
            if (value != null && (access & Opcodes.ACC_STATIC) != 0) {
                Object stored = value;
                // Their text depends on the JDK that runs Maven.
                if (value instanceof Double) {
                    stored = Double.doubleToLongBits((Double) value);
                } else if (value instanceof Float) {
                    stored = Float.floatToIntBits((Float) value);
                }
                mConstants.put(mInternalName.replace('/', '.') + "." + name, descriptor + " " + stored);
            }
            return null;
        }
    }
}
