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

package pro.cyberyon.cocounit.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;

import pro.cyberyon.cocounit.monitor.CoverageMonitor;

/**
 * The per-class answer of {@link Types#isIgnorable} is the name rule's.
 */
public class IgnorableClassIT {

    @Test
    public void aClassIsIgnoredExactlyWhenItsKindOrPackageSaysSo() throws Exception {
        Class<?>[] ignored = { String.class, javax.net.SocketFactory.class, Class.forName("jdk.net.Sockets"),
                Class.forName("sun.misc.Unsafe"), Class.forName("com.sun.net.httpserver.HttpServer"),
                org.xml.sax.InputSource.class, org.w3c.dom.Node.class, CoverageMonitor.class, int[].class,
                IgnorableClassIT[].class, int.class };
        Class<?>[] kept = { ClassWriter.class, Assertions.class };

        for (Class<?> clz : ignored) {
            assertAnswers(true, clz);
        }
        for (Class<?> clz : kept) {
            assertAnswers(false, clz);
        }
    }

    /** Twice: the second call reads the stored answer. */
    private static void assertAnswers(boolean expected, Class<?> clz) {
        boolean byName = clz.isArray() || clz.isPrimitive() || Types.isIgnorableBinName(clz.getName());
        Assertions.assertEquals(expected, byName, clz.getName());
        Assertions.assertEquals(expected, Types.isIgnorable(clz), clz.getName());
        Assertions.assertEquals(expected, Types.isIgnorable(clz), clz.getName());
    }
}
