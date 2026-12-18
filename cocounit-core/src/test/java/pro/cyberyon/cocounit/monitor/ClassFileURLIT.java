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

package pro.cyberyon.cocounit.monitor;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;

import pro.cyberyon.cocounit.io.FileRecorder;

/**
 * A class's URL taken from where its loader read it must equal the
 * class path lookup's, or the Maven side never matches it.
 */
public class ClassFileURLIT {

    @Test
    public void aClassFromAFolderOrAJarIsLinkedToTheURLItsLoaderGives() throws Exception {
        Path root = tempDirectory("class file url ");
        Path folder = root.resolve("classes");
        writeClass(folder, "p/A$B");
        Path jar = root.resolve("lib.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), new Manifest())) {
            addClass(out, "p/C.class", "p/C");
        }
        Path dotted = root.resolve("dotted");
        writeClass(dotted, "q/D");
        Files.createDirectories(root.resolve("b"));
        URL dottedURL = new File(root.toFile(), "b/../dotted").toURI().toURL();
        Assertions.assertTrue(dottedURL.toExternalForm().contains("/../"));
        try (URLClassLoader loader = new URLClassLoader(
                new URL[] { folder.toUri().toURL(), jar.toUri().toURL(), dottedURL }, null)) {
            Class<?> nested = loader.loadClass("p.A$B");
            Class<?> fromJar = loader.loadClass("p.C");
            Class<?> fromDotted = loader.loadClass("q.D");

            CoverageMonitor.clean();
            CoverageMonitor.t(nested);
            CoverageMonitor.t(fromJar);
            CoverageMonitor.t(fromDotted);

            Assertions.assertEquals(
                    new HashSet<String>(Arrays.asList(loader.getResource("p/A$B.class").toExternalForm(),
                            loader.getResource("p/C.class").toExternalForm(),
                            loader.getResource("q/D.class").toExternalForm())),
                    recordedURLsUnder(root));
        }
    }

    @Test
    public void aClassOfTheApplicationLoaderIsLinkedToTheURLItGives() {
        CoverageMonitor.clean();
        CoverageMonitor.t(ClassWriter.class);

        Assertions.assertTrue(Arrays.asList(CoverageMonitor.getURLs())
                .contains(ClassWriter.class.getResource("ClassWriter.class").toExternalForm()));
    }

    @Test
    public void aClassFromAMultiReleaseJarIsLinkedToTheVersionedEntry() throws Exception {
        Path root = tempDirectory("multi release ");
        Path jar = root.resolve("lib.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Multi-Release", "true");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            addClass(out, "p/M.class", "p/M");
            addClass(out, "META-INF/versions/9/p/M.class", "p/M");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[] { jar.toUri().toURL() }, null)) {
            Class<?> multiRelease = loader.loadClass("p.M");

            CoverageMonitor.clean();
            CoverageMonitor.t(multiRelease);

            String expected = loader.getResource("p/M.class").toExternalForm();
            Assertions.assertEquals(Collections.singleton(expected), recordedURLsUnder(root));
            if (!System.getProperty("java.specification.version").startsWith("1.")) {
                Assertions.assertTrue(expected.endsWith("!/META-INF/versions/9/p/M.class"));
            }
        }
    }

    @Test
    public void aClassGeneratedAtRunTimeIsLinkedAsToday() throws Exception {
        Method privateLookupIn = null;
        try {
            privateLookupIn = MethodHandles.class.getMethod("privateLookupIn", Class.class, MethodHandles.Lookup.class);
        } catch (NoSuchMethodException e) {
            Assumptions.assumeTrue(false, "MethodHandles.privateLookupIn needs Java 9");
        }
        Path root = tempDirectory("generated ");
        Path jar = root.resolve("lib.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), new Manifest())) {
            addClass(out, "p/C.class", "p/C");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[] { jar.toUri().toURL() }, null)) {
            Class<?> host = loader.loadClass("p.C");
            Object lookup = privateLookupIn.invoke(null, host, MethodHandles.lookup());
            Class<?> generated = (Class<?>) MethodHandles.Lookup.class.getMethod("defineClass", byte[].class)
                    .invoke(lookup, classBytes("p/G"));

            CoverageMonitor.clean();
            CoverageMonitor.t(generated);

            Assertions.assertNull(generated.getResource("G.class"));
            Assertions.assertTrue(recordedURLsUnder(root).stream().noneMatch(url -> url.endsWith("p/G.class")));
        }
    }

    @Test
    public void aLoaderGivingAnotherCopyAsAResourceIsLinkedAsToday() throws Exception {
        Path root = tempDirectory("another copy ");
        writeClass(root.resolve("parent"), "p/D");
        writeClass(root.resolve("child"), "p/D");
        try (URLClassLoader parent = new URLClassLoader(new URL[] { root.resolve("parent").toUri().toURL() }, null);
                URLClassLoader child = new URLClassLoader(new URL[] { root.resolve("child").toUri().toURL() },
                        parent) {
                    @Override
                    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                        synchronized (getClassLoadingLock(name)) {
                            if (!name.startsWith("p.")) {
                                return super.loadClass(name, resolve);
                            }
                            Class<?> loaded = findLoadedClass(name);
                            return loaded != null ? loaded : findClass(name);
                        }
                    }
                }) {
            Class<?> copy = child.loadClass("p.D");

            CoverageMonitor.clean();
            CoverageMonitor.t(copy);

            Assertions.assertEquals(Collections.singleton(child.getResource("p/D.class").toExternalForm()),
                    recordedURLsUnder(root));
            Assertions.assertTrue(recordedURLsUnder(root).stream().noneMatch(url -> url.contains("/child/")));
        }
    }

    @Test
    public void aClassLoadedAfterItsLoaderGainsAURLIsFound() throws Exception {
        Method addURL = null;
        try {
            addURL = URLClassLoader.class.getDeclaredMethod("addURL", URL.class);
            addURL.setAccessible(true);
        } catch (Exception e) {
            Assumptions.assumeTrue(false, "URLClassLoader.addURL cannot be opened here");
        }
        Path root = tempDirectory("added url ");
        writeClass(root.resolve("classes"), "p/E");
        Path jar = root.resolve("lib.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), new Manifest())) {
            addClass(out, "p/L.class", "p/L");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[] { root.resolve("classes").toUri().toURL() }, null)) {
            CoverageMonitor.clean();
            CoverageMonitor.t(loader.loadClass("p.E"));
            addURL.invoke(loader, jar.toUri().toURL());
            CoverageMonitor.t(loader.loadClass("p.L"));

            String expected = "jar:" + jar.toUri().toURL().toExternalForm() + "!/p/L.class";
            Assertions.assertEquals(expected, loader.getResource("p/L.class").toExternalForm());
            Assertions.assertTrue(Arrays.asList(CoverageMonitor.getURLs()).contains(expected));
        }
    }

    @Test
    public void aClassWithANonAsciiNameIsLinkedAsToday() throws Exception {
        Path root = tempDirectory("non ascii ");
        writeClass(root.resolve("classes"), "p/\u00C9");
        try (URLClassLoader loader = new URLClassLoader(new URL[] { root.resolve("classes").toUri().toURL() }, null)) {
            Class<?> accented = loader.loadClass("p.\u00C9");

            CoverageMonitor.clean();
            CoverageMonitor.t(accented);

            Assertions.assertEquals(Collections.singleton(loader.getResource("p/\u00C9.class").toExternalForm()),
                    recordedURLsUnder(root));
        }
    }

    @Test
    public void aClassInANamedModuleIsLinkedAsToday() throws Exception {
        Class<?> moduleLayer = null;
        try {
            moduleLayer = Class.forName("java.lang.ModuleLayer");
        } catch (ClassNotFoundException e) {
            Assumptions.assumeTrue(false, "modules need Java 9");
        }
        Path root = tempDirectory("named module ");
        Path jar = root.resolve("lib.jar");
        ClassWriter descriptor = new ClassWriter(0);
        descriptor.visit(Opcodes.V9, Opcodes.ACC_MODULE, "module-info", null, null, null);
        ModuleVisitor module = descriptor.visitModule("m.n", 0, null);
        module.visitRequire("java.base", Opcodes.ACC_MANDATED, null);
        module.visitEnd();
        descriptor.visitEnd();
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), new Manifest())) {
            out.putNextEntry(new JarEntry("module-info.class"));
            out.write(descriptor.toByteArray());
            out.closeEntry();
            addClass(out, "p/N.class", "p/N");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[] { jar.toUri().toURL() }, null)) {
            Class<?> finder = Class.forName("java.lang.module.ModuleFinder");
            Class<?> configuration = Class.forName("java.lang.module.Configuration");
            Object found = finder.getMethod("of", Path[].class).invoke(null, (Object) new Path[] { jar });
            Object boot = moduleLayer.getMethod("boot").invoke(null);
            Object resolved = configuration
                    .getMethod("resolve", finder, finder, Collection.class)
                    .invoke(moduleLayer.getMethod("configuration").invoke(boot), found,
                            finder.getMethod("of", Path[].class).invoke(null, (Object) new Path[0]),
                            Collections.singleton("m.n"));
            Function<String, ClassLoader> toLoader = name -> loader;
            moduleLayer.getMethod("defineModules", configuration, List.class, Function.class).invoke(null,
                    resolved, Collections.singletonList(boot), toLoader);
            Class<?> named = Class.forName("p.N", false, loader);

            CoverageMonitor.clean();
            CoverageMonitor.t(named);

            URL today = named.getResource("N.class");
            Assertions.assertEquals(
                    today == null ? Collections.emptySet() : Collections.singleton(today.toExternalForm()),
                    recordedURLsUnder(root));
        }
    }

    @Test
    public void aJarReadForItsIndexIsNotRecordedAsAFile() throws Exception {
        Path root = tempDirectory("jar index ");
        Path jar = root.resolve("lib.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), new Manifest())) {
            addClass(out, "p/J.class", "p/J");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[] { jar.toUri().toURL() }, null)) {
            Class<?> indexed = loader.loadClass("p.J");
            try {
                System.setSecurityManager(new FileRecorder(new String[] { "jar" }));
            } catch (UnsupportedOperationException | SecurityException e) {
                Assumptions.assumeTrue(false, "System.setSecurityManager is refused here");
            }
            try {
                CoverageMonitor.clean();
                CoverageMonitor.t(indexed);
            } finally {
                System.setSecurityManager(null);
            }

            Set<String> recorded = recordedURLsUnder(root);
            Assertions.assertTrue(recorded.contains(loader.getResource("p/J.class").toExternalForm()));
            Assertions.assertTrue(recorded.stream().noneMatch(url -> url.startsWith("file:")));
        }
    }

    /**
     * Never @TempDir: the monitor drops file:/tmp/ URLs on Linux. Never the
     * working directory either: shade's reduced POM moves failsafe's basedir
     * into target, so the build directory is found from the test classes.
     */
    private static Path tempDirectory(String prefix) throws Exception {
        Path testClasses = Paths.get(ClassFileURLIT.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return Files.createTempDirectory(testClasses.getParent(), prefix);
    }

    private static Set<String> recordedURLsUnder(Path root) {
        String rootName = root.getFileName().toString().replace(" ", "%20");
        return Arrays.stream(CoverageMonitor.getURLs()).filter(url -> url.contains(rootName))
                .collect(Collectors.toSet());
    }

    private static void writeClass(Path folder, String internalName) throws IOException {
        Path file = folder.resolve(internalName + ".class");
        Files.createDirectories(file.getParent());
        Files.write(file, classBytes(internalName));
    }

    private static void addClass(JarOutputStream out, String entryName, String internalName) throws IOException {
        out.putNextEntry(new JarEntry(entryName));
        out.write(classBytes(internalName));
        out.closeEntry();
    }

    private static byte[] classBytes(String internalName) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        writer.visitEnd();
        return writer.toByteArray();
    }
}
