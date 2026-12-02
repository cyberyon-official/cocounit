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

package pro.cyberyon.cocounit.instrument;

import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.agent.Instr;

/**
 * Records the class whose instances are created without running any
 * constructor by Objenesis (used, e.g., by Mockito to create mocks
 * and by Kryo).  The probes of a class are in its constructors and
 * static methods, so real (instance) methods called on such instances,
 * e.g., on a mock that calls real methods, were not observed.
 *
 * The class is the first argument of ObjenesisBase.getInstantiatorOf
 * (invoked for each instance created with Objenesis.newInstance) and of
 * InstantiatorStrategy.newInstantiatorOf.
 */
public class InstantiatorMethodVisitor extends MethodVisitor {

    /** Internal name of the Objenesis base class */
    private static final String OBJENESIS_BASE_VM = "org/objenesis/ObjenesisBase";

    /** Descriptor of the instrumented methods */
    private static final String INSTANTIATOR_OF_DESC = "(Ljava/lang/Class;)Lorg/objenesis/instantiator/ObjectInstantiator;";

    /** Name of the touch method for constructor-less instances */
    private static final String HIERARCHY_TOUCH_MNAME = "h";

    /**
     * Returns true if the given (non-static) method receives, as its
     * first argument, a class to instantiate without constructor.
     */
    public static boolean isInstantiatorMethod(String className, int access, String name, String desc) {
        if ((access & Opcodes.ACC_STATIC) != 0 || !desc.equals(INSTANTIATOR_OF_DESC)) {
            return false;
        }
        return (name.equals("getInstantiatorOf") && className.equals(OBJENESIS_BASE_VM))
            || name.equals("newInstantiatorOf");
    }

    public InstantiatorMethodVisitor(MethodVisitor mv) {
        super(Instr.ASM_API_VERSION, mv);
    }

    @Override
    public void visitCode() {
        super.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM, HIERARCHY_TOUCH_MNAME,
                "(Ljava/lang/Class;)V", false);
    }
}
