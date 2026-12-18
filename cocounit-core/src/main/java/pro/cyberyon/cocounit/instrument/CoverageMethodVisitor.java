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

package pro.cyberyon.cocounit.instrument;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.AbstractMap;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.agent.Instr;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import pro.cyberyon.cocounit.monitor.ReflectionMonitor;
import pro.cyberyon.cocounit.util.Types;

/**
 * {@link MethodVisitor} that instruments code for collecting class coverage. We
 * instrument code by inserting static method calls to {@link CoverageMonitor}.
 * 
 * This class also implements one optimization. Namely, instead of inserting
 * touch method at each place, we keep set of seen classes in between two
 * labels. If there was no label, there is no reason to insert a touch
 * invocation for the same class.
 */
public final class CoverageMethodVisitor extends MethodVisitor {

    /** Class where the method being visited belongs */
    protected final String mClassName;

    /** Access modifiers */
    private final int mAccess;

    /** Method name */
    protected final String mMethodName;

    /** Method descriptor */
    private final String mMethodDesc;

    /** Classfile major version */
    private final int mClassVersion;

    /** Set of classes that has been seen since the last label */
    private final Set<String> mSeenClasses;

    /** Probe id of the class being visited */
    private final int mClassProbeId;

    /** Declared fields: name to access modifiers */
    private final Map<String, Integer> mDeclaredFields;

    /** Computing methods (name and descriptor) to the fields they write */
    private final Map<String, Set<String>> mComputingMethods;

    /** Probe id of the surrounded method */
    private int mComputingProbeId;

    /** Int or long static field just read, or null */
    private String mCounterField;

    /** Constants pushed since that read, minus additions */
    private int mCounterConstants;

    /** Static arrays, collections and atomics read: owner and name */
    private final Set<Map.Entry<String, String>> mHolderFields;

    /** Start of the surrounded code, or null */
    private Label mComputingStart;

    /** False for a class loaded from a jar */
    private final boolean mIsFromDirectory;

    /** See CoverageClassVisitor */
    private final boolean mOwnContainersDropped;

    /** NEW instructions awaiting their constructor call */
    private int mPendingNews;

    /** Count unique probes */
    private final AtomicInteger mProbeCounter;

    /**
     * Methods of {@link Class} that are replaced by the invocation of
     * {@link ReflectionMonitor} (name + descriptor of the method in
     * ReflectionMonitor, which takes the class as the first argument).
     * Methods of {@link Class} that are not implemented by the monitor
     * (e.g., getModule added in Java 9) are not replaced, as the
     * replaced invocation would fail with NoSuchMethodError.
     */
    private static final Set<String> sReflectionMonitorMethods = collectReflectionMonitorMethods();

    /** Name prefixes of the java.util methods that store a value */
    private static final String[] MUTATOR_PREFIXES = { "add", "offer", "push", "put", "set", "compute", "merge",
            "replace", "lazySet", "compareAnd", "weakCompare", "getAnd", "increment", "decrement", "accumulate",
            "update", "insert", "transfer", "tryTransfer", "fill", "copy", "parallel", "load", "drain", "toArray",
            "and", "or", "xor" };

    /**
     * Constructor.
     *
     * @param computingMethods
     *            Methods to surround; the visit adds the ones it finds
     */
    public CoverageMethodVisitor(String className, int classProbeId, AtomicInteger probeCounter, int access,
            String methodName, String methodDesc, MethodVisitor mv, int classVersion,
            Map<String, Integer> declaredFields, Map<String, Set<String>> computingMethods,
            boolean isFromDirectory, boolean ownContainersDropped) {
        super(Instr.ASM_API_VERSION, mv);
        this.mDeclaredFields = declaredFields;
        this.mComputingMethods = computingMethods;
        this.mIsFromDirectory = isFromDirectory;
        this.mOwnContainersDropped = ownContainersDropped;
        this.mClassName = className;
        this.mClassProbeId = classProbeId;
        this.mProbeCounter = probeCounter;
        this.mAccess = access;
        this.mMethodName = methodName;
        this.mMethodDesc = methodDesc;
        this.mClassVersion = classVersion;
        this.mSeenClasses = new HashSet<String>();
        this.mHolderFields = new LinkedHashSet<Map.Entry<String, String>>();
    }

    // METHOD VISITOR INTERFACE

    @Override
    public void visitLdcInsn(Object cst) {
        if (cst instanceof Integer || cst instanceof Long) {
            mCounterConstants++;
        } else {
            mCounterField = null;
        }
        // We use this method to support accesses to .class.
        if (cst instanceof Type) {
            int sort = ((Type) cst).getSort();
            if (sort == Type.OBJECT) {
                String className = Types.descToInternalName(((Type) cst).getDescriptor());
                insertTInvocation0(className, mProbeCounter.incrementAndGet());
            }
        }
        mv.visitLdcInsn(cst);
    }

    @Override
    public void visitCode() {
        Set<String> writtenFields = mComputingMethods.get(mMethodName + mMethodDesc);
        if (isStaticBlock()) {
            insertStartInvocation(null);
        } else if (!isNonPrivateInit() && writtenFields != null) {
            insertStartInvocation(writtenFields);
        }
        if (isNonPrivateStaticMethod() || isNonPrivateInit() || isStaticBlock()) {
            insertTInvocation0(mClassName, mClassProbeId);
        } else if (mIsFromDirectory && (mAccess & Opcodes.ACC_PRIVATE) == 0) {
            // An earlier test class may have built the receiver.
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            loadProbeValue(mClassProbeId);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                    Instr.COVERAGE_MONITOR_FIELD_MNAME, Instr.OBJECT_I_V_DESC, false);
        }
        mv.visitCode();
    }

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
        mCounterField = null;
        if (owner.equals("java/lang/reflect/Field") && name.startsWith("set")
                && !name.equals("setAccessible")) {
            insertStoredFieldInvocation(desc);
            // No array has this name: the constructor always links.
            registerConstructorWithArguments("");
        }
        if (opcode == Opcodes.INVOKEINTERFACE) {
            // Instrument invocation to interface (to ensure that we collect
            // annotations).
            insertTInvocation0(owner, mProbeCounter.incrementAndGet());
            mv.visitMethodInsn(opcode, owner, name, desc, itf);
        } else if (opcode == Opcodes.INVOKEVIRTUAL && owner.equals(Instr.CLASS_CLASS_INTERNAL_NAME)
                && (!name.equals("forName") && (!name.equals("newInstance")))
                && isReflectionMonitorMethod(name, desc)) {
            // We have special treatment for reflection invocation: we insert
            // invocation to our monitor and delegate the invocation to the
            // actual reflection method. Note that we ignore static and
            // non-public methods: forName. Also, we ignore newInstance
            // invocation as constructor is already instrumented, so we want to
            // avoid double coverage monitor invocation.
            insertReflectionInvocation(name, desc);
        } else {
            // Static methods of interfaces are not inherited.
            if (opcode == Opcodes.INVOKESTATIC && !itf) {
                insertTInvocation0(owner, mProbeCounter.incrementAndGet());
            }
            mv.visitMethodInsn(opcode, owner, name, desc, itf);
        }
        // A class only loaded runs no code that records it.
        if (mIsFromDirectory && desc.endsWith(")Ljava/lang/Class;") && (name.equals("loadClass")
                || owner.equals(Instr.CLASS_CLASS_INTERNAL_NAME) && name.equals("forName"))) {
            mv.visitInsn(Opcodes.DUP);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM, Instr.COVERAGE_MONITOR_MNAME,
                    Instr.CLASS_V_DESC, false);
        }
        // After the call: computeIfAbsent and updateAndGet compute the value inside.
        if (isMutator(owner, name)) {
            insertStoredInvocations();
        }
        if (opcode == Opcodes.INVOKESPECIAL && name.equals("<init>") && hasConstructorWindow()
                && mComputingStart == null) {
            if (mPendingNews == 0) {
                Set<String> writtenFields = mComputingMethods.get(mMethodName + mMethodDesc);
                if (writtenFields != null) {
                    // The window would hide the caller's arguments.
                    mv.visitLdcInsn(Type.getObjectType(mClassName));
                    mv.visitLdcInsn(String.join(";", writtenFields));
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                            Instr.COVERAGE_MONITOR_WRITTEN_MNAME, Instr.CLASS_STRING_V_DESC, false);
                }
                // The verifier refuses a handler over super(...).
                insertStartInvocation(null);
            } else {
                mPendingNews--;
            }
        }
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String desc) {
        String field = owner + '.' + name;
        // A counter's value never comes from the caller.
        boolean isCounter = field.equals(mCounterField) && mCounterConstants == 0;
        mCounterField = opcode == Opcodes.GETSTATIC && (desc.equals("I") || desc.equals("J")) ? field : null;
        mCounterConstants = 0;
        if (opcode == Opcodes.PUTSTATIC && desc.startsWith("[") && isDeclaredField(owner, name)
                && (mDeclaredFields.get(name) & Opcodes.ACC_FINAL) != 0) {
            mv.visitInsn(Opcodes.DUP);
            mv.visitLdcInsn(Type.getObjectType(owner));
            mv.visitLdcInsn(name);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                    Instr.COVERAGE_MONITOR_INITIALIZED_MNAME, Instr.OBJECT_CLASS_STRING_V_DESC, false);
        }
        if (opcode == Opcodes.PUTSTATIC && !isCounter) {
            insertWrittenInvocation(owner, name, desc);
        } else if (opcode == Opcodes.GETSTATIC) {
            if (isHolderField(name, desc) && !Types.isIgnorableInternalName(owner)) {
                mHolderFields.add(new AbstractMap.SimpleImmutableEntry<String, String>(owner, name));
            }
            String className = Types.descToInternalName(desc);
            // Collect declaring class.
            if (!Types.isPrimitiveDesc(desc) && !Types.isIgnorableBinName(className)) {
                insertFInvocation(owner, name, desc);
            }
            // A supertype of the owner may declare the field.
            // Its initializer records it in the first test only.
            if (!isDeclaredField(owner, name)) {
                insertTInvocation0(owner, mProbeCounter.incrementAndGet());
            }
        }
        mv.visitFieldInsn(opcode, owner, name, desc);
    }

    @Override
    public void visitInsn(int opcode) {
        if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.LCONST_1) {
            mCounterConstants++;
        } else if (opcode == Opcodes.IADD || opcode == Opcodes.LADD || opcode == Opcodes.ISUB
                || opcode == Opcodes.LSUB) {
            mCounterConstants--;
        } else if (opcode < Opcodes.DUP || opcode > Opcodes.DUP2_X2) {
            mCounterField = null;
        }
        if (mComputingStart != null && opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) {
            insertStopInvocation();
        }
        if (opcode >= Opcodes.IASTORE && opcode <= Opcodes.SASTORE) {
            insertStoredInvocations();
        }
        mv.visitInsn(opcode);
    }

    @Override
    public void visitMaxs(int maxStack, int maxLocals) {
        if (mComputingStart != null) {
            Label handler = new Label();
            // Visited last, hence after the handlers of the method.
            mv.visitTryCatchBlock(mComputingStart, handler, handler, null);
            mv.visitLabel(handler);
            if (mClassVersion >= Opcodes.V1_6) {
                mv.visitFrame(Opcodes.F_FULL, 0, new Object[0], 1, new Object[] { "java/lang/Throwable" });
            }
            insertStopInvocation();
            mv.visitInsn(Opcodes.ATHROW);
        }
        mv.visitMaxs(maxStack, maxLocals);
    }

    /**
     * This method is part of an optimization. Whenever we encounter a new
     * label, clean the set of seen classes (as the jump may happen to the
     * label).
     */
    @Override
    public void visitLabel(Label label) {
        mSeenClasses.clear();
        mCounterField = null;
        super.visitLabel(label);
    }

    @Override
    public void visitIntInsn(int opcode, int operand) {
        if (opcode == Opcodes.NEWARRAY) {
            mCounterField = null;
        } else {
            mCounterConstants++;
        }
        mv.visitIntInsn(opcode, operand);
    }

    @Override
    public void visitVarInsn(int opcode, int var) {
        mCounterField = null;
        mv.visitVarInsn(opcode, var);
    }

    @Override
    public void visitTypeInsn(int opcode, String type) {
        mCounterField = null;
        if (opcode == Opcodes.NEW) {
            mPendingNews++;
        }
        mv.visitTypeInsn(opcode, type);
    }

    @Override
    public void visitJumpInsn(int opcode, Label label) {
        mCounterField = null;
        mv.visitJumpInsn(opcode, label);
    }

    @Override
    public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... bsmArgs) {
        mCounterField = null;
        mv.visitInvokeDynamicInsn(name, desc, bsm, bsmArgs);
    }

    @Override
    public void visitMultiANewArrayInsn(String desc, int dims) {
        mCounterField = null;
        mv.visitMultiANewArrayInsn(desc, dims);
    }

    // x. (we tried). Previous approach would insert all invocations to the
    // monitor when return or throw are encountered. Note that this
    // approach is not safe: if there is an exception from any of the
    // called methods, classes that are before that method would not
    // be recorded.
    
    // TOUCH INVOCATIONS
    private void loadProbeValue(int probeId) {
        if (probeId <= 127) {
            mv.visitIntInsn(Opcodes.BIPUSH, probeId);
        } else if (probeId <= 32767) {
            mv.visitIntInsn(Opcodes.SIPUSH, probeId);
        } else {
            mv.visitLdcInsn(new Integer(probeId));
        }
    }

    protected void insertTInvocation(String className, int probeId) {
        mv.visitLdcInsn(Type.getType("L" + className + ";"));
        loadProbeValue(probeId);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                Instr.COVERAGE_MONITOR_MNAME, Instr.CLASS_I_V_DESC, false);
    }

    protected void insertFInvocation(String owner, String name, String desc) {
        mv.visitFieldInsn(Opcodes.GETSTATIC, owner, name, desc);
        // We need different id for field accesses.
        loadProbeValue(mProbeCounter.incrementAndGet());
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                Instr.COVERAGE_MONITOR_FIELD_MNAME, Instr.OBJECT_I_V_DESC, false);
    }

    /** Null fields: the window opens whatever the method writes. */
    private void insertStartInvocation(Set<String> writtenFields) {
        mComputingProbeId = mProbeCounter.incrementAndGet();
        mv.visitLdcInsn(Type.getObjectType(mClassName));
        loadProbeValue(mComputingProbeId);
        if (writtenFields != null) {
            mv.visitLdcInsn(String.join(";", writtenFields));
        }
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM, Instr.COVERAGE_MONITOR_START_MNAME,
                writtenFields == null ? Instr.CLASS_I_V_DESC : Instr.CLASS_I_STRING_V_DESC, false);
        mComputingStart = new Label();
        // Classes seen before must be touched again inside.
        visitLabel(mComputingStart);
    }

    private void insertStopInvocation() {
        loadProbeValue(mComputingProbeId);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                Instr.COVERAGE_MONITOR_STOP_MNAME, Instr.I_V_DESC, false);
    }

    private void insertWrittenInvocation(String owner, String name, String desc) {
        if (!registerLinkingWrite(owner, name)) {
            return;
        }
        if (desc.equals("Ljava/lang/instrument/Instrumentation;")) {
            mv.visitInsn(Opcodes.DUP);
            mv.visitLdcInsn(Type.getObjectType(owner));
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                    Instr.COVERAGE_MONITOR_WRITTEN_INSTRUMENTATION_MNAME, Instr.OBJECT_CLASS_V_DESC, false);
            return;
        }
        mv.visitLdcInsn(Type.getObjectType(owner));
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                isDeclaredField(owner, name) ? Instr.COVERAGE_MONITOR_WRITTEN_MNAME
                        : Instr.COVERAGE_MONITOR_WRITTEN_HIERARCHY_MNAME,
                Instr.CLASS_V_DESC, false);
    }

    /** Store into the static containers this method read; it cannot tell which one. */
    private void insertStoredInvocations() {
        for (Map.Entry<String, String> field : mHolderFields) {
            if (registerLinkingWrite(field.getKey(), field.getValue())
                    && !(mOwnContainersDropped && field.getKey().equals(mClassName))) {
                mv.visitLdcInsn(Type.getObjectType(field.getKey()));
                mv.visitLdcInsn(field.getValue());
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                        Instr.COVERAGE_MONITOR_STORED_MNAME, Instr.CLASS_STRING_V_DESC, false);
            }
        }
    }

    /** Hands a copy of the Field below the stored value to the monitor. */
    private void insertStoredFieldInvocation(String desc) {
        // Stack: field, object, value.
        if (Type.getArgumentTypes(desc)[1].getSize() == 1) {
            mv.visitInsn(Opcodes.DUP2_X1);
            mv.visitInsn(Opcodes.POP2);
            mv.visitInsn(Opcodes.DUP_X2);
        } else {
            mv.visitInsn(Opcodes.DUP2_X2);
            mv.visitInsn(Opcodes.POP2);
            mv.visitInsn(Opcodes.DUP2_X2);
            mv.visitInsn(Opcodes.POP);
        }
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                Instr.COVERAGE_MONITOR_STORED_FIELD_MNAME, Instr.FIELD_V_DESC, false);
    }

    /** Registers a computing method; false for the writes that link nothing. */
    private boolean registerLinkingWrite(String owner, String name) {
        if (isDeclaredField(owner, name)) {
            // The compiler and JaCoCo write synthetic fields.
            if (isStaticBlock() || (mDeclaredFields.get(name) & Opcodes.ACC_SYNTHETIC) != 0) {
                return false;
            }
            if ((mAccess & Opcodes.ACC_STATIC) != 0 && mMethodDesc.startsWith("()")) {
                registerWrittenField(name);
            }
            registerConstructorWithArguments(name);
        }
        return true;
    }

    /** A static field that may hold stored values: an array or a java.util type. */
    static boolean isHolderField(String name, String desc) {
        // A `$` name is compiler-made: $VALUES, $SwitchMap$, $jacocoData.
        return (desc.startsWith("[") || desc.startsWith("Ljava/util/")) && !name.contains("$");
    }

    /** A java.util call that stores a value, or System.arraycopy. */
    private static boolean isMutator(String owner, String name) {
        if (owner.equals(Instr.SYSTEM_CLASS_INTERNAL_NAME)) {
            return name.equals("arraycopy");
        }
        if (!owner.startsWith("java/util/")) {
            return false;
        }
        for (String prefix : MUTATOR_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private boolean isDeclaredField(String owner, String name) {
        return owner.equals(mClassName) && mDeclaredFields.containsKey(name);
    }

    protected void insertReflectionInvocation(String name, String desc) {
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, Instr.REFLECTION_MONITOR_CLASS_INTERNAL_NAME, name,
                toReflectionMonitorDesc(desc), false);
    }

    /**
     * Returns true if {@link ReflectionMonitor} implements the given
     * method of {@link Class}.
     */
    private static boolean isReflectionMonitorMethod(String name, String desc) {
        return sReflectionMonitorMethods.contains(name + toReflectionMonitorDesc(desc));
    }

    private static String toReflectionMonitorDesc(String desc) {
        return desc.replaceFirst("\\(", "(Ljava/lang/Class;");
    }

    private static Set<String> collectReflectionMonitorMethods() {
        Set<String> methods = new HashSet<String>();
        for (Method method : ReflectionMonitor.class.getDeclaredMethods()) {
            int modifiers = method.getModifiers();
            if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers)) {
                methods.add(method.getName() + Type.getMethodDescriptor(method));
            }
        }
        return Collections.unmodifiableSet(methods);
    }

    /**
     * Checks if the class name belongs to a set of classes that should be
     * ignored; if not, an invocation to coverage monitor is inserted.
     * 
     * @param className
     *            Name of the class to be passed to coverage monitor.
     */
    private void insertTInvocation0(String className, int probeId) {
        // Check if class name has been seen since the last label.
        if (!mSeenClasses.add(className)) return;
        // Check if this class name should be ignored.
        if (Types.isIgnorableInternalName(className)) return;

        // x. (we tried). Surround invocation of monitor with
        // try/finally. This approach did not work in some cases as I
        // was using local variables to save exception exception that
        // has to be thrown; however, the same local variable may be
        // used in finally block, so I would override.

        // NOTE: The following is deprecated and excluded from code
        // (see monitor for new approach and accesses to fields):
        // We check if class contains "$" in which case we assume (without
        // consequences) that the class is inner and we invoke coverage method
        // that takes string as input. The reason for this special treatment is
        // access policy, as the inner class may be private and we cannot load
        // its .class. (See 57f5365935d26d2e6c47ec368612c6b003a2da79 for the
        // test that is throwing an exception without this.) However, note
        // that this slows down the execution a lot.
        // boolean isNonInnerClass = !className.contains("$");
        boolean isNonInnerClass = true;
        // See the class visitor; currently we override
        // the version number to 49 for all classes that have lower version
        // number (so else branch should not be executed for this reason any
        // more). Earlier comment: Note that we have to use class name in case
        // of classes that have classfiles with major version of 48 or lower
        // as ldc could not load .class prior to version 49 (in theory we
        // could generate a method that does it for us, as the compiler
        // would do, but then we would change bytecode too much).
        if (isNonInnerClass && mClassVersion >= Opcodes.V1_5) {
            insertTInvocation(className, probeId);
        } else {
            // DEPRECATED: This part is deprecated and should never be executed.
            // Using Class.forName(className) was very slow.
            mv.visitLdcInsn(className.replaceAll("/", "."));
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, Names.COVERAGE_MONITOR_VM,
                    Instr.COVERAGE_MONITOR_MNAME, Instr.STRING_V_DESC, false);
        }
    }

    // INTERNAL

    /**
     * Returns true if visited method is non private and name is <init>.
     * 
     * Initially it looked that we may need to collect private constructors too
     * because of reflection calls. However, to get constructor to be invoked,
     * we already collected the class.
     */
    protected boolean isNonPrivateInit() {
        // As inner classes may have private constructor too, we have to
        // instrument these constructors as well; at the moment, we do not
        // optimize for private constructors.
        return /* (mAccess & Opcodes.ACC_PRIVATE) == 0 && */ mMethodName.equals("<init>");
    }

    private boolean hasConstructorWindow() {
        return mIsFromDirectory && isNonPrivateInit();
    }

    /** Its window would hide its arguments from a static write. */
    private void registerConstructorWithArguments(String field) {
        if (hasConstructorWindow() && !mMethodDesc.startsWith("()")) {
            registerWrittenField(field);
        }
    }

    private void registerWrittenField(String field) {
        String method = mMethodName + mMethodDesc;
        Set<String> fields = mComputingMethods.get(method);
        if (fields == null) {
            fields = new TreeSet<String>();
            mComputingMethods.put(method, fields);
        }
        fields.add(field);
    }

    /**
     * Returns true if visited method is non private and static.
     * 
     * See comment for {@link #isNonPrivateInit()}.
     */
    protected boolean isNonPrivateStaticMethod() {
        return (mAccess & Opcodes.ACC_PRIVATE) == 0 && (mAccess & Opcodes.ACC_STATIC) != 0;
    }

    /**
     * Returns true if static block.
     */
    protected boolean isStaticBlock() {
        return mMethodName.equals("<clinit>");
    }
}
