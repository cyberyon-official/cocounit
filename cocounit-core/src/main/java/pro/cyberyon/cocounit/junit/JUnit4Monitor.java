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

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.Runner;
import org.junit.runner.RunWith;
import org.junit.runners.Suite;
import org.junit.runners.model.RunnerBuilder;

public class JUnit4Monitor {

    /* Depth of calls in this class to support Suite.class.
     * Unfortunately it is static now, but we may want to do
     * ThreadLocal eventually. */
    private static int recursiveDepth  = 0;

    public static Runner runnerForClass(RunnerBuilder builder, Class<?> testClass) throws Throwable {
        // Support for Suite.class.  We want to ignore it, as we want
        // to run classes that are in the Suite and not Suite itself.
        RunWith anno = testClass.getAnnotation(RunWith.class);
        if (anno != null && anno.value() == Suite.class) {
            return builder.runnerForClass(testClass);
        }
        try {
            recursiveDepth++;
            return runnerForClass0(builder, testClass);
        } finally {
            recursiveDepth--;
        }
    }
    
    /**
     * JUnit4 support.
     */
    public static Runner runnerForClass0(RunnerBuilder builder, Class<?> testClass) throws Throwable {
        if (recursiveDepth > 1 ||
            isOnStack(0, CoverageRunner.class.getCanonicalName())) {
            return builder.runnerForClass(testClass);
        }
        AffectingBuilder affectingBuilder = new AffectingBuilder();
        Runner runner = affectingBuilder.runnerForClass(testClass);
        // A class that is not affected is skipped, unless it is not a
        // JUnit 3/4 test class (e.g., a JUnit Jupiter test class for
        // which the JUnit Vintage engine asks a runner): the skipping
        // runner would then be reported as a test.
        if (runner != null && isJUnit3Or4TestClass(testClass)) {
            return runner;
        }
        CoverageMonitor.clean();
        Runner wrapped = builder.runnerForClass(testClass);
        if (wrapped == null) {
            // Not a test class for this builder: e.g., the JUnit
            // Vintage engine asks for a runner for every public class,
            // including JUnit Jupiter test classes.
            return null;
        }
        return new CoverageRunner(testClass, wrapped, CoverageMonitor.getURLs());
    }
    
    /**
     * Returns true if JUnit 3 or 4 would run the given class as a test
     * class: a JUnit 3 test, a class with a runner (@RunWith), an
     * ignored class, a class with a static suite() method, or a class
     * with JUnit 4 test methods.
     */
    static boolean isJUnit3Or4TestClass(Class<?> testClass) {
        if (junit.framework.Test.class.isAssignableFrom(testClass)
                || testClass.isAnnotationPresent(RunWith.class)
                || testClass.isAnnotationPresent(Ignore.class)) {
            return true;
        }
        try {
            if (Modifier.isStatic(testClass.getMethod("suite").getModifiers())) {
                return true;
            }
        } catch (NoSuchMethodException ex) {
            // Not a suite.
        }
        for (Method method : testClass.getMethods()) {
            if (method.isAnnotationPresent(Test.class)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if the given name is on stack more than the given number of times.
     * This method uses startsWith to check if the given name is on stack, so
     * one can pass a package name too.
     *
     * Intentionally duplicate.
     */
    private static boolean isOnStack(int moreThan, String canonicalName) {
        StackTraceElement[] stackTrace = Thread.currentThread().getStackTrace();
        int count = 0;
        for (StackTraceElement element : stackTrace) {
            if (element.getClassName().startsWith(canonicalName)) {
                count++;
            }
        }
        return count > moreThan;
    }
}
