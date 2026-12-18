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

package pro.cyberyon.cocounit.agent;

import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;

/**
 * A jar class's own static containers get no "stored" probe when the
 * monitor would drop its result.
 */
public class StoredProbeIT {

    private static final ClassLoader TEST_LOADER = StoredProbeIT.class.getClassLoader();

    @Test
    public void aJarClassGetsNoStoredProbeForItsOwnStaticContainer() throws Exception {
        Path dir = tempDirectory();
        URL jar = writeJar(dir.resolve("h.jar"), "p/H.class", createHolder());
        try (URLClassLoader loader = new URLClassLoader(new URL[] { jar }, TEST_LOADER)) {
            Assertions.assertEquals(new HashSet<String>(Arrays.asList("p/Other")),
                    storedOwners(new CocounitCFT().transform(loader, "p/H", null, domain(jar), createHolder())));
            Assertions.assertEquals(new HashSet<String>(Arrays.asList("p/H", "p/Other")),
                    storedOwners(new CocounitCFT().transform(loader, "p/H", null, domain(dir.toUri().toURL()),
                            createHolder())));
        }
    }

    @Test
    public void aClassGeneratedWithAJarCodeSourceStaysLinkedByItsStore() throws Exception {
        Path dir = tempDirectory();
        // The jar does not hold p/H: H has no class file URL.
        URL jar = writeJar(dir.resolve("other.jar"), "p/Other.txt", new byte[0]);
        ProtectionDomain domain = domain(jar);
        try (URLClassLoader loader = new URLClassLoader(new URL[] { jar }, TEST_LOADER) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (!name.equals("p.H")) {
                    return super.findClass(name);
                }
                byte[] instrumented = new CocounitCFT().transform(this, "p/H", null, domain, createHolder());
                return defineClass(name, instrumented, 0, instrumented.length, domain);
            }
        }) {
            Class<?> holder = loader.loadClass("p.H");
            CoverageMonitor.clean();
            // Uncleanable URLs of earlier tests survive clean().
            List<String> earlierURLs = Arrays.asList(CoverageMonitor.getURLs());
            CoverageMonitor.t(ClassWriter.class);
            Set<String> classWriterURLs = new HashSet<String>(Arrays.asList(CoverageMonitor.getURLs()));
            classWriterURLs.removeAll(earlierURLs);
            holder.getMethod("add", Object.class).invoke(null, "value");
            CoverageMonitor.clean();
            CoverageMonitor.t(holder);

            Assertions.assertFalse(classWriterURLs.isEmpty());
            Assertions.assertTrue(Arrays.asList(CoverageMonitor.getURLs()).containsAll(classWriterURLs));
        }
    }

    /**
     * Shade moves the working directory; target comes from code source.
     * Not @TempDir: the monitor drops file:/tmp/ URLs on Linux.
     */
    private static Path tempDirectory() throws Exception {
        Path testClasses = Paths.get(StoredProbeIT.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return Files.createTempDirectory(testClasses.getParent(), "stored-probe");
    }

    private static ProtectionDomain domain(URL location) {
        return new ProtectionDomain(new CodeSource(location, (Certificate[]) null), null);
    }

    private static URL writeJar(Path path, String entry, byte[] content) throws Exception {
        try (OutputStream file = Files.newOutputStream(path); JarOutputStream jar = new JarOutputStream(file)) {
            jar.putNextEntry(new JarEntry(entry));
            jar.write(content);
            jar.closeEntry();
        }
        return path.toUri().toURL();
    }

    /** Owners of the classes the inserted "stored" probes name. */
    private static Set<String> storedOwners(byte[] classfile) {
        final Set<String> owners = new HashSet<String>();
        new ClassReader(classfile).accept(new ClassVisitor(Instr.ASM_API_VERSION) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Instr.ASM_API_VERSION) {
                    private String mLastType;

                    @Override
                    public void visitLdcInsn(Object value) {
                        if (value instanceof Type) {
                            mLastType = ((Type) value).getInternalName();
                        }
                    }

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String desc,
                            boolean isInterface) {
                        if (owner.equals(Names.COVERAGE_MONITOR_VM) && name.equals(Instr.COVERAGE_MONITOR_STORED_MNAME)) {
                            owners.add(mLastType);
                        }
                    }
                };
            }
        }, 0);
        return owners;
    }

    /** p/H: add(Object) stores into H's own static list, addOther(Object) into p/Other's. */
    private static byte[] createHolder() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "p/H", null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "list", "Ljava/util/List;", null, null)
                .visitEnd();
        MethodVisitor init = writer.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        init.visitCode();
        init.visitTypeInsn(Opcodes.NEW, "java/util/ArrayList");
        init.visitInsn(Opcodes.DUP);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/ArrayList", "<init>", "()V", false);
        init.visitFieldInsn(Opcodes.PUTSTATIC, "p/H", "list", "Ljava/util/List;");
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();
        addStore(writer, "add", "p/H");
        addStore(writer, "addOther", "p/Other");
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static void addStore(ClassWriter writer, String methodName, String owner) {
        MethodVisitor store = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, methodName,
                "(Ljava/lang/Object;)V", null, null);
        store.visitCode();
        store.visitFieldInsn(Opcodes.GETSTATIC, owner, "list", "Ljava/util/List;");
        store.visitVarInsn(Opcodes.ALOAD, 0);
        store.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/List", "add", "(Ljava/lang/Object;)Z", true);
        store.visitInsn(Opcodes.POP);
        store.visitInsn(Opcodes.RETURN);
        store.visitMaxs(0, 0);
        store.visitEnd();
    }
}
