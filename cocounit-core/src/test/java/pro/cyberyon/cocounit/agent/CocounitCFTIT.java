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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import pro.cyberyon.cocounit.Config;

/**
 * A class that cannot be instrumented becomes a dependency of every test.
 */
public class CocounitCFTIT {

    @Test
    public void aClassLoaderBuiltForJava5IsInstrumented() throws Exception {
        assertGivesCocounitClasses(Opcodes.V1_5);
    }

    @Test
    public void aClassLoaderBuiltForJava8IsInstrumented() throws Exception {
        assertGivesCocounitClasses(Opcodes.V1_8);
    }

    /** Only the inserted code makes this loader find a class. */
    private static void assertGivesCocounitClasses(int classVersion) throws Exception {
        ClassLoader testLoader = CocounitCFTIT.class.getClassLoader();
        byte[] instrumented = new CocounitCFT().transform(testLoader, "p/NullLoader", null, null,
                createNullLoader(classVersion));
        Class<?> loaderClass = new ClassLoader(testLoader) {
            Class<?> define() {
                return defineClass("p.NullLoader", instrumented, 0, instrumented.length);
            }
        }.define();
        ClassLoader loader = (ClassLoader) loaderClass.getConstructor().newInstance();

        Assertions.assertSame(Config.class, loader.loadClass(Config.class.getName()));
        Assertions.assertNull(loader.loadClass("p.Other"));
    }

    private static byte[] createNullLoader(int classVersion) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(classVersion, Opcodes.ACC_PUBLIC, "p/NullLoader", null, "java/lang/ClassLoader", null);
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/ClassLoader", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();
        MethodVisitor loadClass = writer.visitMethod(Opcodes.ACC_PUBLIC, "loadClass",
                "(Ljava/lang/String;)Ljava/lang/Class;", null, null);
        loadClass.visitCode();
        loadClass.visitInsn(Opcodes.ACONST_NULL);
        loadClass.visitInsn(Opcodes.ARETURN);
        loadClass.visitMaxs(0, 0);
        loadClass.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }
}
