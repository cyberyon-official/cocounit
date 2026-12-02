/*
 * Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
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

import java.lang.instrument.ClassFileTransformer;
import java.nio.charset.StandardCharsets;
import java.security.ProtectionDomain;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import pro.cyberyon.cocounit.Names;

/**
 * Records the classes mocked with Mockito as dependencies of the
 * running test.
 *
 * Mockito does not run the constructors of mocks (the inline mock maker
 * skips their code, others use Objenesis), and the probes of a class
 * are in its constructors and static methods, so the real methods
 * called on a mock (e.g., with CALLS_REAL_METHODS, or on a spy of a
 * class), which are instance methods, are not observed.  The mock
 * makers of Mockito (MockMaker.createMock and createStaticMock) are
 * instrumented to record the mocked class, its superclasses and its
 * interfaces (Mockito classes are otherwise not instrumented).
 */
public class MockMakerCFT implements ClassFileTransformer {

    /** Package of Mockito */
    private static final String MOCKITO_PACKAGE_VM = "org/mockito/";

    /** Name of the methods of MockMaker that create mocks */
    private static final String CREATE_MOCK_MNAME = "createMock";

    /** Descriptor of MockMaker.createMock */
    private static final String CREATE_MOCK_DESC =
        "(Lorg/mockito/mock/MockCreationSettings;Lorg/mockito/invocation/MockHandler;)Ljava/lang/Object;";

    /** Name of MockMaker.createStaticMock (Mockito 3.4+) */
    private static final String CREATE_STATIC_MOCK_MNAME = "createStaticMock";

    /** Prefix of the descriptor of MockMaker.createStaticMock */
    private static final String CREATE_STATIC_MOCK_DESC_PREFIX =
        "(Ljava/lang/Class;Lorg/mockito/mock/MockCreationSettings;Lorg/mockito/invocation/MockHandler;)";

    /** Monitor method that records a mocked class from mock settings */
    private static final String MOCK_TOUCH_MNAME = "m";

    /** Monitor method that records a class with its hierarchy */
    private static final String HIERARCHY_TOUCH_MNAME = "h";

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
            ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        if (loader == null || className == null || !className.startsWith(MOCKITO_PACKAGE_VM)
                || classBeingRedefined != null
                // Quick check before parsing the class.
                || !new String(classfileBuffer, StandardCharsets.ISO_8859_1).contains(CREATE_MOCK_MNAME)
                && !new String(classfileBuffer, StandardCharsets.ISO_8859_1).contains(CREATE_STATIC_MOCK_MNAME)) {
            return null;
        }
        try {
            ClassReader classReader = new ClassReader(classfileBuffer);
            ClassWriter classWriter = new ClassWriter(classReader, ClassWriter.COMPUTE_MAXS);
            MockMakerClassVisitor visitor = new MockMakerClassVisitor(classWriter);
            classReader.accept(visitor, 0);
            return visitor.mIsModified ? classWriter.toByteArray() : null;
        } catch (Throwable ex) {
            // Unsupported class file (e.g., too new): leave it as is.
            return null;
        }
    }

    private static class MockMakerClassVisitor extends ClassVisitor {
        private boolean mIsModified;

        MockMakerClassVisitor(ClassVisitor cv) {
            super(Instr.ASM_API_VERSION, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
            if ((access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                return mv;
            }
            if (name.equals(CREATE_MOCK_MNAME) && desc.equals(CREATE_MOCK_DESC)) {
                mIsModified = true;
                return new TouchArgumentMethodVisitor(mv, MOCK_TOUCH_MNAME, "(Ljava/lang/Object;)V");
            } else if (name.equals(CREATE_STATIC_MOCK_MNAME) && desc.startsWith(CREATE_STATIC_MOCK_DESC_PREFIX)) {
                mIsModified = true;
                return new TouchArgumentMethodVisitor(mv, HIERARCHY_TOUCH_MNAME, "(Ljava/lang/Class;)V");
            }
            return mv;
        }
    }

    /**
     * Passes the first argument of the method to the given monitor
     * method, at the beginning of the method.
     */
    private static class TouchArgumentMethodVisitor extends MethodVisitor {
        private final String mMonitorMethodName;
        private final String mMonitorMethodDesc;

        TouchArgumentMethodVisitor(MethodVisitor mv, String monitorMethodName, String monitorMethodDesc) {
            super(Instr.ASM_API_VERSION, mv);
            this.mMonitorMethodName = monitorMethodName;
            this.mMonitorMethodDesc = monitorMethodDesc;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM, mMonitorMethodName,
                    mMonitorMethodDesc, false);
        }
    }
}
