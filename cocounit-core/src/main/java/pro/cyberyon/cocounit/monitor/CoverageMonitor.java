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

package pro.cyberyon.cocounit.monitor;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.security.CodeSource;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

import pro.cyberyon.cocounit.Config;
import pro.cyberyon.cocounit.Names;
import pro.cyberyon.cocounit.log.Log;
import pro.cyberyon.cocounit.research.Research;
import pro.cyberyon.cocounit.util.Types;

/**
 * Monitor notified in runtime of various dependencies.
 */
public final class CoverageMonitor {

    /** Class name for ClassLoader */
    private static final String CLASS_LOADER_NAME = ClassLoader.class.getName();

    /** Class name of the instrumentation that the JVM gives to agents */
    private static final String JVM_INSTRUMENTATION_NAME = "sun.instrument.InstrumentationImpl";

    /** Collected classes */
    private static final Set<Class<?>> sClasses = new HashSet<Class<?>>();

    // private static final String TMP_DIR_PATH =
    // System.getProperty("java.io.tmpdir");
    /** Local of temporary files on Unit */
    private static final String TMP_FILE_PREFIX = "file:/tmp/";
    private static final String TMP_JAR_PREFIX = "jar:file:/tmp/";

    /** H2's own files, .<id>.temp.db, and the copy Storer.hold makes */
    private static final List<String> DATABASE_FILE_SUFFIXES = Arrays.asList(".mv.db", ".lock.db", ".trace.db",
            ".mv.db.tempFile", ".mv.db.newFile", ".mv.db.temp", ".mv.db.held");

    /** H2's threads load the driver's classes from Cocounit's jar. */
    private static final File CORE_LOCATION = findCoreLocation();

    /** Windows counterpart of /tmp; null on other systems */
    private static final String WINDOWS_TMP_DIR = File.separatorChar == '/' ? null : System.getenv("TMP");

    /** Is the program running on Unix machine */
    private static final boolean IS_UNIX;

    /** Collected urls */
    private static final Set<String> sURLs = new HashSet<String>();

    /** Collected urls that should not be removed on clean */
    private static final Set<String> sUncleanableURLs = new HashSet<String>();
    
    /** Strings used to identify URL for JUnit */
    private static final String JUNIT_FRAMEWORK_URL_PART = "!/" + Names.JUNIT_FRAMEWORK_PACKAGE_VM;
    private static final String ORG_JUNIT_URL_PART = "!/" + Names.ORG_JUNIT_PACKAGE_VM;
    private static final String ORG_HAMCREST_URL_PART = "!/" + Names.ORG_HAMCREST_VM;
    private static final String ORG_APACHE_MAVEN_URL_PART = "!/" + Names.ORG_APACHE_MAVEN_VM;

    /** Clock for this monitor */
    private static final ReentrantLock sLock = new ReentrantLock();

    /** Size of probe array, used to optimize execution */
    private static final int PROBE_ARRAY_SIZE = 8192;
    private static final int PROBE_SIZE_MASK = PROBE_ARRAY_SIZE - 1;
    /** Probe array */
    private static final Class<?>[] PROBE_ARRAY = new Class<?>[PROBE_ARRAY_SIZE];

    /** Class to the external form of its URL, or null */
    private static final ClassValue<String> sClassURLs = new ClassValue<String>() {
        @Override
        protected String computeValue(Class<?> clz) {
            String classFileURL = classFileURL(clz);
            if (classFileURL != null) {
                return classFileURL;
            }
            String className = clz.getName();
            String resourceName = className.substring(className.lastIndexOf(".") + 1).concat(".class");
            try {
                URL url = clz.getResource(resourceName);
                return url == null ? null : url.toExternalForm();
            } catch (SecurityException ex) {
                Log.w("Unable to obtain resource because of security reasons.");
                return null;
            }
        }
    };

    /** Parent-first loaders: they define the copy getResource gives. */
    private static final Set<String> CLASS_PATH_LOADER_NAMES = new HashSet<String>(Arrays.asList(
            URLClassLoader.class.getName(), "jdk.internal.loader.ClassLoaders$AppClassLoader",
            "sun.misc.Launcher$AppClassLoader"));

    private static final Method GET_MODULE;
    private static final Method IS_NAMED;

    static {
        Method getModule = null;
        Method isNamed = null;
        try {
            getModule = Class.class.getMethod("getModule");
            isNamed = getModule.getReturnType().getMethod("isNamed");
        } catch (NoSuchMethodException ex) {
            // Java 8 has no modules.
        }
        GET_MODULE = getModule;
        IS_NAMED = isNamed;
    }

    /** Jar location to its class entries, never held open */
    private static final Map<String, Set<String>> sJarClassEntries = new ConcurrentHashMap<String, Set<String>>();

    /** Class to the URLs its static values and constructors used */
    private static final Map<Class<?>, Set<String>> sStaticValueURLs = new HashMap<Class<?>, Set<String>>();

    /**
     * Classes whose static-value URLs sURLs already holds.
     * Every static-value URL also enters sURLs, or this breaks.
     */
    private static final Set<Class<?>> sReplayedClasses = new HashSet<Class<?>>();

    /** Probe ids of the methods already started */
    private static final Set<Integer> sStartedIds = ConcurrentHashMap.newKeySet();

    /** Probe id to the thread and class computing now */
    private static final Map<Integer, Map.Entry<Thread, Class<?>>> sComputing =
            new ConcurrentHashMap<Integer, Map.Entry<Thread, Class<?>>>();

    /** Classes written since the last new URL */
    private static final Set<Class<?>> sWrittenClasses = ConcurrentHashMap.newKeySet();

    /** Loader to class name to its static final arrays */
    private static final Map<ClassLoader, Map<String, Set<String>>> sArrayConstants =
            Collections.synchronizedMap(new WeakHashMap<ClassLoader, Map<String, Set<String>>>());

    /** Class to its static final arrays: true while empty */
    private static final ClassValue<Map<String, Boolean>> sIsEmptyArray = new ClassValue<Map<String, Boolean>>() {
        @Override
        protected Map<String, Boolean> computeValue(Class<?> clz) {
            Map<String, Boolean> isEmptyArray = new ConcurrentHashMap<String, Boolean>();
            Map<String, Set<String>> classes = sArrayConstants.get(clz.getClassLoader());
            Set<String> fields = classes == null ? null : classes.get(clz.getName());
            if (fields != null) {
                for (String field : fields) {
                    // No probe spoke for it: nobody has read it yet.
                    isEmptyArray.put(field, true);
                }
            }
            return isEmptyArray;
        }
    };

    // FRAMEWORK AND RUNTIME

    /**
     * Clean dynamically collected coverage.
     */
    public static void clean() {
        try {
            sLock.lock();
            clean0();
        } finally {
            sLock.unlock();
        }
    }

    public static void cleanCaches() {
        try {
            sLock.lock();
            sClasses.clear();
            ClassesCache.clean();
            Arrays.fill(PROBE_ARRAY, null);
        } finally {
            sLock.unlock();
        }
    }

    // Unsed for tests only.
    public static void cleanUncleanable() {
        try {
            sLock.lock();
            sUncleanableURLs.clear();
        } finally {
            sLock.unlock();
        }
    }

    private static void clean0() {
        sClasses.clear();
        sURLs.clear();
        sReplayedClasses.clear();
        ClassesCache.clean();
        Arrays.fill(PROBE_ARRAY, null);
    }

    /**
     * Add the given urls to dynamically collected info. Note that this method
     * is not invoked by instrumented code but rather by some other parts of our
     * system to preset some values.
     */
    public static void addURLs(String... urls) {
        try {
            sLock.lock();
            addURLs0(urls);
        } finally {
            sLock.unlock();
        }
    }

    private static void addURLs0(String[] urls) {
        for (String url : urls) {
            sURLs.add(url);
        }
        sWrittenClasses.clear();
    }

    public static void addUncleanableURLs(String externalForm) {
        try {
            sLock.lock();
            if (!filterURL(externalForm)) {
                sUncleanableURLs.add(externalForm);
            }
        } finally {
            sLock.unlock();
        }
    }
    
    /**
     * Returns the set of dynamically collected urls. Note that this method is
     * invoked from other parts of our system to obtain the collected data.
     */
    public static String[] getURLs() {
        try {
            sLock.lock();
            return getURLs0();
        } finally {
            sLock.unlock();
        }
    }

    private static String[] getURLs0() {
        List<String> result = new ArrayList<String>();
        for (String url : sURLs) {
            result.add(url);
        }
        for (String url : sUncleanableURLs) {
            result.add(url);
        }

        // Uncleanable URLs should only be used in runs that have on
        // test in one JVM, so there is no reason to clean this set.
        // sUncleanableURLs.clear();

        return result.toArray(new String[result.size()]);
    }

    /** Records the class, its superclasses and its interfaces. */
    public static void h(Class<?> clz) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            t(c);
            for (Class<?> i : c.getInterfaces()) {
                t(i);
            }
        }
    }

    /**
     * Touch method for a mock about to be created by Mockito: records
     * the mocked class and the extra interfaces (with their
     * hierarchies) of the given MockCreationSettings (see
     * {@link #h(Class)}).
     */
    public static void m(Object mockCreationSettings) {
        if (mockCreationSettings == null) {
            return;
        }
        try {
            Class<?> settingsClass = mockCreationSettings.getClass();
            Object type = settingsClass.getMethod("getTypeToMock").invoke(mockCreationSettings);
            if (type instanceof Class<?>) {
                h((Class<?>) type);
            }
            Object extraInterfaces = settingsClass.getMethod("getExtraInterfaces").invoke(mockCreationSettings);
            if (extraInterfaces instanceof Iterable<?>) {
                for (Object extraInterface : (Iterable<?>) extraInterfaces) {
                    if (extraInterface instanceof Class<?>) {
                        h((Class<?>) extraInterface);
                    }
                }
            }
        } catch (Throwable ex) {
            Log.w("Unable to record the class of a mock: " + ex);
        }
    }

    /**
     * Touch method. Instrumented code invokes this method to collect class
     * coverage.
     * 
     * IMPORTANT: "synchronized" on the following method leads to slow execution
     * for a large number of invocation (even in sequential code).
     * {@link Semaphore} is (slightly) faster but it may be too much for the
     * moment.
     */
    public static void t(Class<?> clz) {
        // Must be non null and type of interest.
        if (clz == null || ClassesCache.check(clz) || Types.isIgnorable(clz)) {
            return;
        }

        // Check and assign id to this class (this must be synchronized).
        try {
            sLock.lock();
            if (!sClasses.add(clz)) {
                return;
            }
            Set<String> staticValueURLs = sStaticValueURLs.get(clz);
            if (staticValueURLs != null) {
                if (sReplayedClasses.add(clz) && sURLs.addAll(staticValueURLs)) {
                    sWrittenClasses.clear();
                }
                for (Map.Entry<Thread, Class<?>> computing : sComputing.values()) {
                    if (computing.getValue() != clz) {
                        getOrCreateStaticValueURLs(computing.getValue()).addAll(staticValueURLs);
                    }
                }
            }
        } finally {
            sLock.unlock();
        }
        // Jar instance methods have no probes; interfaces have no constructor.
        h(clz);

        String url = sClassURLs.get(clz);
        // If no URL obtained, return.
        if (url == null) {
            return;
        }
        recordURL(url);
    }

    /**
     * Touch method, which also accepts probe id. The id can be used to optimize
     * execution.
     * 
     * The current optimization is as follows: we check if index at probeId
     * location is set; if yes, then we do nothing, but if not, we set it and
     * invoke original touch method. As we use limited size of probe array, we
     * have to check length as we may have more probes than array allows.
     */
    public static void t(Class<?> clz, int probeId) {
        if (clz != null) {
            int index = probeId & PROBE_SIZE_MASK;
            if (PROBE_ARRAY[index] != clz) {
                PROBE_ARRAY[index] = clz;
                t(clz);
            }
        }
    }

    /**
     * Touch method. This method is invoked when a static field is read. We need
     * this method as the type of the filed may be declared private (e.g., inner
     * class), so we need a way to get that type; unfortunately, we cannot use
     * class literal, as we get java.lang.IllegalAccessError. Note that this
     * method is invoked only for GETFIELD as for test selection PUTFIELD may
     * not matter.
     */
    public static void f(Object o) {
        if (o != null && !(o instanceof Class<?>)) {
            t(o.getClass());
        }
    }

    /**
     * Touch method, which also accepts probe id. The probe id can be used to
     * optimize execution.
     * 
     * See {@link #t(Class, int)} for further comments.
     */
    public static void f(Object o, int probeId) {
        if (o instanceof Proxy) {
            // t ignores most proxy classes, hence their interfaces.
            h(o.getClass());
        } else if (o != null && !(o instanceof Class<?>)) {
            t(o.getClass(), probeId);
        }
    }

    // STATIC VALUES

    /** Start of a constructor or static value computation. Only its first call counts. */
    public static void startComputing(Class<?> clz, int probeId) {
        if (sStartedIds.add(probeId)) {
            sComputing.put(probeId, currentThreadComputing(clz));
            // What the test already used has to be recorded again.
            cleanCaches();
        }
    }

    /** End of the method with the given probe id. */
    public static void stopComputing(int probeId) {
        Map.Entry<Thread, Class<?>> computing = sComputing.get(probeId);
        if (computing != null && computing.getKey() == Thread.currentThread()) {
            sComputing.remove(probeId);
        }
    }

    /** Write to a static field. The value may come from the caller. */
    public static void written(Class<?> clz) {
        // No lock here: the write may be in a loop.
        if (sWrittenClasses.contains(clz) || sComputing.containsValue(currentThreadComputing(clz))) {
            return;
        }
        try {
            sLock.lock();
            getOrCreateStaticValueURLs(clz).addAll(sURLs);
            sWrittenClasses.add(clz);
        } finally {
            sLock.unlock();
        }
    }

    /** Write to a static field that a superclass may declare. */
    public static void writtenHierarchy(Class<?> clz) {
        for (Class<?> c = clz; c != null && !Types.isIgnorable(c); c = c.getSuperclass()) {
            written(c);
        }
    }

    /** Store into a static array, collection or atomic of the class. */
    public static void stored(Class<?> clz) {
        String url = sClassURLs.get(clz);
        // Library caches would link every test class.
        if (url == null || !url.startsWith("jar:")) {
            writtenHierarchy(clz);
        }
    }

    /** Declares the static final arrays of a newly instrumented class. */
    public static void addArrayConstants(ClassLoader loader, String className, Set<String> fields) {
        if (!fields.isEmpty()) {
            sArrayConstants.putIfAbsent(loader, new ConcurrentHashMap<String, Set<String>>());
            sArrayConstants.get(loader).put(className, fields);
        }
    }

    /** Write of an array to a static final field. */
    public static void initialized(Object array, Class<?> clz, String field) {
        Map<String, Boolean> isEmptyArray = sIsEmptyArray.get(clz);
        if (array == null || Array.getLength(array) == 0) {
            // Once filled, a field links for good.
            isEmptyArray.putIfAbsent(field, true);
        } else {
            isEmptyArray.put(field, false);
        }
    }

    /** Store into a static container, unless an empty array. */
    public static void stored(Class<?> clz, String field) {
        if (!Boolean.TRUE.equals(sIsEmptyArray.get(clz).get(field))) {
            stored(clz);
        }
    }

    /** Write to static fields, unless all hold empty arrays. */
    public static void written(Class<?> clz, String fields) {
        if (!areEmptyArrays(clz, fields)) {
            written(clz);
        }
    }

    /** Start of a method that writes the given static fields. */
    public static void startComputing(Class<?> clz, int probeId, String fields) {
        if (!sStartedIds.contains(probeId) && !areEmptyArrays(clz, fields)) {
            startComputing(clz, probeId);
        }
    }

    private static boolean areEmptyArrays(Class<?> clz, String fields) {
        Map<String, Boolean> isEmptyArray = sIsEmptyArray.get(clz);
        // -1 keeps the empty name of a reflective store.
        for (String field : fields.split(";", -1)) {
            if (!Boolean.TRUE.equals(isEmptyArray.get(field))) {
                return false;
            }
        }
        return true;
    }

    /** Store through reflection; only a static field links. */
    public static void storedField(Field field) {
        // A null field throws from the reflective call itself.
        if (field != null && Modifier.isStatic(field.getModifiers())) {
            // Until Java 12, reflection may replace static final arrays.
            sIsEmptyArray.get(field.getDeclaringClass()).put(field.getName(), false);
            stored(field.getDeclaringClass());
        }
    }

    /** Write of an {@link java.lang.instrument.Instrumentation} to a static field. */
    public static void writtenInstrumentation(Object instrumentation, Class<?> clz) {
        // The JVM's attach thread hands this object to agents.
        if (instrumentation == null || !instrumentation.getClass().getName().equals(JVM_INSTRUMENTATION_NAME)
                || !Thread.currentThread().getName().equals("Attach Listener")) {
            writtenHierarchy(clz);
        }
    }

    private static Map.Entry<Thread, Class<?>> currentThreadComputing(Class<?> clz) {
        return new AbstractMap.SimpleImmutableEntry<Thread, Class<?>>(Thread.currentThread(), clz);
    }

    // IO SUPPORT

    static {
        IS_UNIX = System.getProperty("file.separator").equals("/");
    }

    /**
     * Records the given file as a dependency after some filtering.
     * 
     * @param f
     *            File to record as a dependency
     */
    public static void addFileURL(File f) {
        String absolutePath = f.getAbsolutePath();
        if (!filterFile(absolutePath)) {
            try {
                recordURL(f.toURI().toURL().toExternalForm());
            } catch (MalformedURLException e) {
                // Never expected.
            }
        }
    }

    // INTERNAL

    /**
     * Records the given external form of URL as a dependency after checking if
     * it should be filtered.
     * 
     * @param externalForm
     */
    protected static void recordURL(String externalForm) {
        if (filterURL(externalForm)) {
            return;
        }

        if (isWellKnownUrl(externalForm)) {
            // Ignore JUnit classes if specified in configuration.
            if (Config.DEPENDENCIES_INCLUDE_WELLKNOWN_V) {
                safeRecordURL(externalForm);
            }
        } else {
            safeRecordURL(externalForm);
        }
    }

    /**
     * Records the given external form of URL as a dependency.
     * 
     * @param externalForm
     */
    private static void safeRecordURL(String externalForm) {
        try {
            sLock.lock();
            if (sURLs.add(externalForm)) {
                sWrittenClasses.clear();
            }
            for (Map.Entry<Thread, Class<?>> computing : sComputing.values()) {
                getOrCreateStaticValueURLs(computing.getValue()).add(externalForm);
            }
        } finally {
            sLock.unlock();
        }
    }

    private static Set<String> getOrCreateStaticValueURLs(Class<?> clz) {
        Set<String> urls = sStaticValueURLs.get(clz);
        if (urls == null) {
            urls = new HashSet<String>();
            sStaticValueURLs.put(clz, urls);
        }
        return urls;
    }

    /** The lookup's answer, from the code source; else null. */
    private static String classFileURL(Class<?> clz) {
        ClassLoader loader = clz.getClassLoader();
        if (loader == null || !CLASS_PATH_LOADER_NAMES.contains(loader.getClass().getName())) {
            return null;
        }
        String className = clz.getName();
        for (int i = 0; i < className.length(); i++) {
            char c = className.charAt(i);
            // The JDK percent-encodes other characters in resource URLs.
            if (c > 127 || !(Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '.')) {
                return null;
            }
        }
        try {
            // A module's resource URL has another form, or is absent.
            if (GET_MODULE != null && (Boolean) IS_NAMED.invoke(GET_MODULE.invoke(clz))) {
                return null;
            }
            CodeSource source = clz.getProtectionDomain().getCodeSource();
            File file = source == null || source.getLocation() == null ? null : toFile(source.getLocation());
            if (file == null) {
                return null;
            }
            String location = source.getLocation().toExternalForm();
            String path = className.replace('.', '/').concat(".class");
            if (!Types.isFromJar(source)) {
                // Resolved as the JDK does, which drops dot segments.
                return new File(file, path).isFile() ? new URL(source.getLocation(), path).toExternalForm() : null;
            }
            Set<String> entries = sJarClassEntries.computeIfAbsent(location, key -> readClassEntries(file));
            return entries.contains(path) ? "jar:" + location + "!/" + path : null;
        } catch (ReflectiveOperationException | SecurityException | MalformedURLException ex) {
            return null;
        }
    }

    /** The jar's class entries; none when unreadable or multi-release. */
    private static Set<String> readClassEntries(File jar) {
        try (JarFile jarFile = new JarFile(jar)) {
            Manifest manifest = jarFile.getManifest();
            // The JVM may load a versioned entry instead.
            if (manifest != null && manifest.getMainAttributes().getValue("Multi-Release") != null) {
                return Collections.emptySet();
            }
            Set<String> entries = new HashSet<String>();
            for (Enumeration<JarEntry> all = jarFile.entries(); all.hasMoreElements();) {
                String name = all.nextElement().getName();
                if (name.endsWith(".class")) {
                    entries.add(name);
                }
            }
            return entries;
        } catch (IOException | SecurityException ex) {
            return Collections.emptySet();
        }
    }

    // FILTERS

    /**
     * Returns true if likely externalForm is related to one of JUnit classes.
     */
    private static boolean isWellKnownUrl(String externalForm) {
        return externalForm.contains(ORG_JUNIT_URL_PART) ||
                externalForm.contains(JUNIT_FRAMEWORK_URL_PART) ||
                externalForm.contains(ORG_HAMCREST_URL_PART) ||
                externalForm.contains(ORG_APACHE_MAVEN_URL_PART);
    }

    private static boolean filterFile(String absolutePath) {
        // Note that we ignore /dev/* files; this was inspired by /dev/random
        // that cannot be hashed as the file has no end :).
        // On Windows, devices and named pipes start with \\.\ (like /dev/)
        return (absolutePath.contains(Config.ROOT_DIR_V)
                || absolutePath.contains(File.separator + Names.COCOUNIT_ROOT_DIR_NAME)
                // H2's own threads read them, off Storer's stack.
                || isDatabaseFileName(new File(absolutePath).getName()) && isBesideRootDir(new File(absolutePath))
                || new File(absolutePath).equals(CORE_LOCATION)
                || absolutePath.contains("junitvmwatcher")
                // || absolutePath.endsWith(".class")
                || absolutePath.startsWith("/dev/")
                || absolutePath.startsWith("\\\\.\\")
                || (WINDOWS_TMP_DIR != null && absolutePath.startsWith(WINDOWS_TMP_DIR)));
    }

    private static File findCoreLocation() {
        CodeSource source = CoverageMonitor.class.getProtectionDomain().getCodeSource();
        return source == null || source.getLocation() == null ? null : toFile(source.getLocation());
    }

    /** Null when the location is not a file. */
    private static File toFile(URL location) {
        try {
            return new File(location.toURI());
        } catch (URISyntaxException | IllegalArgumentException ex) {
            return null;
        }
    }

    /** Also matches H2's temp files, whose suffix carries an id. */
    public static boolean isDatabaseFileName(String name) {
        if (!name.startsWith(Names.DATABASE_NAME + ".")) {
            return false;
        }
        String suffix = name.substring(Names.DATABASE_NAME.length());
        return DATABASE_FILE_SUFFIXES.contains(suffix) || suffix.endsWith(".temp.db");
    }

    /** H2 opens its files through their canonical path. */
    private static boolean isBesideRootDir(File file) {
        try {
            return file.getCanonicalFile().getParentFile()
                    .equals(new File(Config.ROOT_DIR_V).getCanonicalFile().getParentFile());
        } catch (IOException ex) {
            return false;
        }
    }

    private static boolean filterURL(String externalForm) {
        // Filter tmp files. Note that we filter /tmp directory on Unix. We do
        // not use java.io.tmp as its value can be configured.
        if (IS_UNIX && (externalForm.startsWith(TMP_FILE_PREFIX) || externalForm.startsWith(TMP_JAR_PREFIX))) {
            return true;
        }
        // Ignore paths that are specified in configuration.
        if (Config.DEPENDENCIES_IGNORED_PATHS_V != null) {
            if (Config.DEPENDENCIES_IGNORED_PATHS_V.matcher(externalForm).find()) {
                return true;
            }
        }
        return false;
    }
}
