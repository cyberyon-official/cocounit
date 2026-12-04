/*
 * Copyright 2014-present Milos Gligoric
 * Modifications Copyright 2026-present Cyberyon (Cocounit, a fork of Ekstazi)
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

package pro.cyberyon.cocounit.junit;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.security.ProtectionDomain;

import pro.cyberyon.cocounit.agent.Instr;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * {@link ClassFileTransformer} to instrument JUnit to support collecting
 * coverage and finding (non) affected classes.
 */
public class JUnitCFT implements ClassFileTransformer {

    private static class JUnitClassVisitor extends ClassVisitor {
        private final String mClassName;
        
        public JUnitClassVisitor(String className, ClassVisitor cv) {
            super(Instr.ASM_API_VERSION, cv);
            this.mClassName = className;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
            mv = new JUnitMethodVisitor(mClassName, mv);
            return mv;
        }
    }

    private static class JUnitMethodVisitor extends MethodVisitor {
        @SuppressWarnings("unused")
        private final String mClassName;
        
        public JUnitMethodVisitor(String className, MethodVisitor mv) {
            super(Instr.ASM_API_VERSION, mv);
            this.mClassName = className;
        }
        
        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            // TODO: Check the owner.
            if (opcode == Opcodes.INVOKEVIRTUAL && name.equals(JUnitNames.RUNNER_FOR_CLASS_METHOD)
                    && desc.equals("(Ljava/lang/Class;)Lorg/junit/runner/Runner;")) {
                mv.visitMethodInsn(Opcodes.INVOKESTATIC,
                    JUnitNames.JUNIT4_MONITOR_VM,
                    JUnitNames.RUNNER_FOR_CLASS_METHOD,
                    "(L" + JUnitNames.RUNNER_BUILDER_VM + ";Ljava/lang/Class;)Lorg/junit/runner/Runner;",
                    false);
            } else {
                mv.visitMethodInsn(opcode, owner, name, desc, itf);
            }
        }
    }
    
    private static class TestSuiteClassVisitor extends ClassVisitor {

        public TestSuiteClassVisitor(ClassVisitor cv) {
            super(Instr.ASM_API_VERSION, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
            if (name.equals("<init>") && desc.equals("(Ljava/lang/Class;)V")) {
                mv = new TestSuiteMethodVisitor(mv);
            }
            return mv;
        }
    }
    
    public static class TestSuiteMethodVisitor extends MethodVisitor {
        public TestSuiteMethodVisitor(MethodVisitor mv) {
            super(Instr.ASM_API_VERSION, mv);
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String desc) {
            mv.visitFieldInsn(opcode, owner, name, desc);
            if (opcode == Opcodes.PUTFIELD && owner.equals("junit/framework/TestSuite") && name.equals("fTests")
                    && desc.equals("Ljava/util/Vector;")) {
                Label l0 = new Label();
                mv.visitVarInsn(Opcodes.ALOAD, 0);
                mv.visitVarInsn(Opcodes.ALOAD, 1);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, JUnitNames.JUNIT3_MONITOR_VM, "addTestsFromTestCase",
                        "(Ljunit/framework/TestSuite;Ljava/lang/Class;)Z", false);
                mv.visitJumpInsn(Opcodes.IFNE, l0);
                mv.visitInsn(Opcodes.RETURN);
                mv.visitLabel(l0);
            }
        }
    }
    
    /**
     * Inserts, at the beginning of LauncherDiscoveryRequestBuilder.build,
     * an invocation of JUnit5Support.beforeDiscoveryRequestBuilt, which
     * adds the Cocounit post-discovery filter to the request when the
     * JUnit Platform cannot register it with ServiceLoader (before 1.7).
     */
    private static class DiscoveryRequestBuilderClassVisitor extends ClassVisitor {

        public DiscoveryRequestBuilderClassVisitor(ClassVisitor cv) {
            super(Instr.ASM_API_VERSION, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
            if (name.equals(JUnitNames.DISCOVERY_REQUEST_BUILD_MNAME)
                    && desc.equals(JUnitNames.DISCOVERY_REQUEST_BUILD_MDESC)
                    && (access & Opcodes.ACC_STATIC) == 0) {
                mv = new MethodVisitor(Instr.ASM_API_VERSION, mv) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        mv.visitVarInsn(Opcodes.ALOAD, 0);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, JUnitNames.JUNIT5_SUPPORT_VM,
                                JUnitNames.BEFORE_DISCOVERY_REQUEST_BUILT_MNAME, "(Ljava/lang/Object;)V", false);
                    }
                };
            }
            return mv;
        }
    }

    /**
     * Makes each read of SuiteTestDescriptor.failIfNoTests go through
     * JUnit5Suites.failIfNoTests, so that a @Suite does not fail
     * because Cocounit removed all its tests (none is affected).
     */
    private static class SuiteTestDescriptorClassVisitor extends ClassVisitor {

        public SuiteTestDescriptorClassVisitor(ClassVisitor cv) {
            super(Instr.ASM_API_VERSION, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
            return new MethodVisitor(Instr.ASM_API_VERSION, mv) {
                @Override
                public void visitFieldInsn(int opcode, String owner, String fieldName, String fieldDesc) {
                    boolean isFailIfNoTests = opcode == Opcodes.GETFIELD
                            && owner.equals(JUnitNames.SUITE_TEST_DESCRIPTOR_VM)
                            && fieldName.equals(JUnitNames.FAIL_IF_NO_TESTS_FIELD)
                            && (fieldDesc.equals("Z") || fieldDesc.equals("Ljava/lang/Boolean;"));
                    if (!isFailIfNoTests) {
                        super.visitFieldInsn(opcode, owner, fieldName, fieldDesc);
                        return;
                    }
                    // Stack: descriptor -> descriptor, value -> value.
                    super.visitInsn(Opcodes.DUP);
                    super.visitFieldInsn(opcode, owner, fieldName, fieldDesc);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, JUnitNames.JUNIT5_SUITES_VM,
                            JUnitNames.FAIL_IF_NO_TESTS_MNAME,
                            "(Ljava/lang/Object;" + fieldDesc + ")" + fieldDesc, false);
                }
            };
        }
    }

    /** Ignores reflection while JUnit inspects every test class. */
    private static class HierarchicalTestExecutorClassVisitor extends ClassVisitor {

        public HierarchicalTestExecutorClassVisitor(ClassVisitor cv) {
            super(Instr.ASM_API_VERSION, cv);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
            MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
            return new MethodVisitor(Instr.ASM_API_VERSION, mv) {
                @Override
                public void visitMethodInsn(int opcode, String owner, String methodName, String methodDesc, boolean itf) {
                    boolean isInspection = owner.equals(JUnitNames.NODE_TREE_WALKER_VM)
                            && methodName.equals(JUnitNames.NODE_TREE_WALK_MNAME);
                    if (isInspection) {
                        visitReflectionMonitorInsn("pause");
                    }
                    super.visitMethodInsn(opcode, owner, methodName, methodDesc, itf);
                    if (isInspection) {
                        visitReflectionMonitorInsn("resume");
                    }
                }

                private void visitReflectionMonitorInsn(String methodName) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, Instr.REFLECTION_MONITOR_CLASS_INTERNAL_NAME,
                            methodName, "()V", false);
                }
            };
        }
    }

    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
            ProtectionDomain protectionDomain, byte[] classfileBuffer) throws IllegalClassFormatException {
        if (className.equals(JUnitNames.HIERARCHICAL_TEST_EXECUTOR_VM)) {
            ClassReader classReader = new ClassReader(classfileBuffer);
            ClassWriter classWriter = new ClassWriter(classReader, ClassWriter.COMPUTE_MAXS);
            classReader.accept(new HierarchicalTestExecutorClassVisitor(classWriter), 0);
            return classWriter.toByteArray();
        } else if (className.equals(JUnitNames.SUITE_TEST_DESCRIPTOR_VM)) {
            ClassReader classReader = new ClassReader(classfileBuffer);
            ClassWriter classWriter = new ClassWriter(classReader, ClassWriter.COMPUTE_MAXS);
            classReader.accept(new SuiteTestDescriptorClassVisitor(classWriter), 0);
            return classWriter.toByteArray();
        } else if (className.equals(JUnitNames.DISCOVERY_REQUEST_BUILDER_VM)) {
            ClassReader classReader = new ClassReader(classfileBuffer);
            ClassWriter classWriter = new ClassWriter(classReader, ClassWriter.COMPUTE_MAXS);
            classReader.accept(new DiscoveryRequestBuilderClassVisitor(classWriter), 0);
            return classWriter.toByteArray();
        } else if (className.startsWith(JUnitNames.JUNIT_PLATFORM_PACKAGE_VM) ||
                className.startsWith(JUnitNames.JUNIT_JUPITER_PACKAGE_VM)) {
            // JUnit Platform and Jupiter do not create JUnit 4 runners;
            // they are supported via pro.cyberyon.cocounit.junit5 (registered
            // with ServiceLoader), so there is nothing to rewrite.
            return null;
        } else if (className.startsWith("org/apache/tools/ant") ||
                className.startsWith("org/apache/maven") ||
                className.startsWith("org/junit/")) {
            ClassReader classReader = new ClassReader(classfileBuffer);
            ClassWriter classWriter = new ClassWriter(classReader,
            /* ClassWriter.COMPUTE_FRAMES | */ClassWriter.COMPUTE_MAXS);
            JUnitClassVisitor visitor = new JUnitClassVisitor(className, classWriter);
            classReader.accept(visitor, 0);
            return classWriter.toByteArray();
        } else if (className.equals("junit/framework/TestSuite")) {
            ClassReader classReader = new ClassReader(classfileBuffer);
            ClassWriter classWriter = new ClassWriter(classReader,
            ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
            TestSuiteClassVisitor visitor = new TestSuiteClassVisitor(classWriter);
            classReader.accept(visitor, 0);
            return classWriter.toByteArray();
        }
        return null;
    }
}
