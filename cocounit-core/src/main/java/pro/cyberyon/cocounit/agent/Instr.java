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

package pro.cyberyon.cocounit.agent;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import pro.cyberyon.cocounit.Names;
import org.objectweb.asm.Opcodes;

/**
 * List of commonly used constants.
 */
public final class Instr {

    /** Used ASM API */
    public static final int ASM_API_VERSION = Opcodes.ASM9;

    /**
     * Newest class file (major) version that can be instrumented,
     * i.e., the newest version known by the ASM version that is used
     * (e.g., 69 for Java 25).  Derived from ASM so that updating ASM
     * is enough to support new Java versions.
     */
    public static final int MAX_SUPPORTED_CLASS_VERSION = findMaxSupportedClassVersion();
    
    /** Method descriptors */
    public static final String STRING_Z_CLASS_DESC = "(Ljava/lang/String;Z)Ljava/lang/Class;";
    public static final String STRING_CLASS_DESC = "(Ljava/lang/String;)Ljava/lang/Class;";
    public static final String CLASS_V_DESC = "(Ljava/lang/Class;)V";
    public static final String CLASS_I_V_DESC = "(Ljava/lang/Class;I)V";
    public static final String CLASS_I_STRING_V_DESC = "(Ljava/lang/Class;ILjava/lang/String;)V";
    public static final String CLASS_STRING_V_DESC = "(Ljava/lang/Class;Ljava/lang/String;)V";
    public static final String FIELD_V_DESC = "(Ljava/lang/reflect/Field;)V";
    public static final String I_V_DESC = "(I)V";
    public static final String STRING_V_DESC = "(Ljava/lang/String;)V";
    public static final String OBJECT_V_DESC = "(Ljava/lang/Object;)V";
    public static final String OBJECT_I_V_DESC = "(Ljava/lang/Object;I)V";
    public static final String OBJECT_CLASS_V_DESC = "(Ljava/lang/Object;Ljava/lang/Class;)V";
    public static final String OBJECT_CLASS_STRING_V_DESC = "(Ljava/lang/Object;Ljava/lang/Class;Ljava/lang/String;)V";
    public static final String OBJECT_THREAD_V_DESC = "(Ljava/lang/Object;Ljava/lang/Thread;)V";
    public static final String AZ_I_CLASS_V_DESC = "([ZILjava/lang/Class;)V";
    public static final String AZ_I_OBJECT_V_DESC = "([ZILjava/lang/Object;)V";

    /** Internal class names for Tool package */
    public static final String LOADER_MONITOR_CLASS_INTERNAL_NAME = Names.COCOUNIT_PACKAGE_VM + "/monitor/LoaderMonitor";
    public static final String REFLECTION_MONITOR_CLASS_INTERNAL_NAME = Names.COCOUNIT_PACKAGE_VM + "/monitor/ReflectionMonitor";
    public static final String FILE_MONITOR_CLASS_INTERNAL_NAME = Names.COCOUNIT_PACKAGE_VM + "/monitor/FileMonitor";
    public static final String SYSTEM_MONITOR_CLASS_INTERNAL_NAME = Names.COCOUNIT_PACKAGE_VM + "/monitor/SystemMonitor";

    /** Internal class names for SJL */
    public static final String CLASS_CLASS_INTERNAL_NAME = "java/lang/Class";
    public static final String STRING_CLASS_INTERNAL_NAME = "java/lang/String";
    public static final String FILE_CLASS_INTERNAL_NAME = "java/io/File";
    public static final String SYSTEM_CLASS_INTERNAL_NAME = "java/lang/System";

    /** Monitor methods */
    /** Coverage monitor method name for collecting classes */
    public static final String COVERAGE_MONITOR_MNAME = "t";
    /** Coverage monitor method name for field accesses */
    public static final String COVERAGE_MONITOR_FIELD_MNAME = "f";
    /** Coverage monitor method name for a class with its hierarchy */
    public static final String COVERAGE_MONITOR_HIERARCHY_MNAME = "h";
    /** Coverage monitor method names for computed static values */
    public static final String COVERAGE_MONITOR_START_MNAME = "startComputing";
    public static final String COVERAGE_MONITOR_STOP_MNAME = "stopComputing";
    public static final String COVERAGE_MONITOR_WRITTEN_MNAME = "written";
    public static final String COVERAGE_MONITOR_WRITTEN_HIERARCHY_MNAME = "writtenHierarchy";
    public static final String COVERAGE_MONITOR_WRITTEN_INSTRUMENTATION_MNAME = "writtenInstrumentation";
    public static final String COVERAGE_MONITOR_INITIALIZED_MNAME = "initialized";
    public static final String COVERAGE_MONITOR_STORED_MNAME = "stored";
    public static final String COVERAGE_MONITOR_STORED_FIELD_MNAME = "storedField";

    /** Loader monitor method name */
    public static final String LOADER_MONITOR_MNAME = "loadClass";
    /** Loader monitor method descriptor */
    public static final String LOADER_MONITOR_MDESC = "(Ljava/lang/String;)Ljava/lang/Class;";

    /** System runFinalization method name */
    public static final String RUN_FINALIZATION_MNAME = "runFinalization";
    /** System runFinalization method descriptor */
    public static final String RUN_FINALIZATION_MDESC = "()V";
    /** System gc method name */
    public static final String GC_MNAME = "gc";
    /** System gc method descriptor */
    public static final String GC_MDESC = "()V";

    /** createTempFile method in File class */
    public static final String CREATE_TEMP_FILE_MNAME = "createTempFile";
    /** deleteOnExit method in File class */
    public static final String DELETE_ON_EXIT_MNAME = "deleteOnExit";
    /** addShutdownHook method in Runtime */
    public static final String ADD_SHUTDOWN_HOOK_MNAME = "addShutdownHook";

    /** String.startsWith method */
    public static final String STARTS_WITH_MNAME = "startsWith";
    public static final String STARTS_WITH_MDESC = "(Ljava/lang/String;)Z";

    /**
     * Returns the highest major version among the Opcodes.V* constants
     * (e.g., V1_8, V21, V25) of ASM.
     */
    private static int findMaxSupportedClassVersion() {
        // Java 8 is always supported.
        int max = Opcodes.V1_8;
        for (Field field : Opcodes.class.getFields()) {
            if (field.getType() == int.class && Modifier.isStatic(field.getModifiers())
                    && field.getName().matches("V(1_)?\\d+")) {
                try {
                    max = Math.max(max, field.getInt(null) & 0xFFFF);
                } catch (IllegalAccessException ex) {
                    // Ignore (constants are public).
                }
            }
        }
        return max;
    }
}
