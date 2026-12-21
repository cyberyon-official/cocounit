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

package pro.cyberyon.cocounit.hash;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.Checksum;
import java.util.zip.ZipEntry;

import org.objectweb.asm.ClassReader;
import pro.cyberyon.cocounit.log.Log;
import pro.cyberyon.cocounit.util.FileUtil;

/**
 * Hashing helper. This class helps with hashing (class) files. The class can be
 * initialized with several hashing algorithms.
 */
public class Hasher {

    /** Hash value in case of an error/exception */
    protected static final String ERR_HASH = "-1";

    /** Checksum prefix: the class path gives another class or jar */
    public static final String ELSEWHERE = "elsewhere:";

    /** Checksum prefix: the class path gives no such class */
    public static final String MISSING = "missing:";

    /** Gives the classes of the test run; null if unknown */
    private final ClassLoader mClassPath;

    /** Cache: file->hash */
    private final Map<String, String> path2Hash;

    /** Open jars: jar URL->jar. Reopening them for each read is several times slower. */
    private final Map<String, JarFile> mOpenJars;

    /** Instance of CRC32; not null if used */
    private final CRC32 mCRC32;

    /** If not CRC then we use MessageDigest */
    private final MessageDigest mHashAlgorithm;

    /** Flag to indicate that semantic hashing is on */
    protected final boolean mIsSemanticHashing;

    /** The tracked extensions (dependencies.nio) prefixing every checksum */
    private final String mTrackedExtensions;

    private int mComputedChecksums;

    private long mChecksumNanos;

    /** URL, algorithm and SHA-256 of the bytes -> content checksum. */
    private static final Map<String, String> sBuildChecksums = new ConcurrentHashMap<String, String>();

    /**
     * Constructor.
     */
    public Hasher(Algorithm algorithm, boolean isSemanticHashing, String trackedExtensions, ClassLoader classPath) {
        this.mClassPath = classPath;
        this.path2Hash = new HashMap<String, String>();
        this.mOpenJars = new HashMap<String, JarFile>();
        this.mCRC32 = algorithm.equals(Algorithm.CRC32) ? new CRC32() : null;
        this.mIsSemanticHashing = isSemanticHashing;
        this.mTrackedExtensions = trackedExtensions;

        MessageDigest md = null;
        if (mCRC32 == null) {
            try {
                md = MessageDigest.getInstance(algorithm.name());
            } catch (NoSuchAlgorithmException e) {
                Log.e(algorithm + " not supported.  Will use CRC64.");
            }
        }
        this.mHashAlgorithm = md;
    }

    /**
     * Hashes all resources at the given URLs and returns mapping from file path
     * (for each url) to hash.
     */
    public synchronized Map<String, String> hashURLs(URL[] urls) {
        Map<String, String> hashes = new HashMap<String, String>();
        for (URL url : urls) {
            if (url != null) {
                String externalForm = url.toExternalForm();
                String hash = hashURL(url, externalForm);
                hashes.put(externalForm, hash);
            }
        }
        return hashes;
    }

    public synchronized Map<String, String> hashURLs(Set<URL> urls) {
        Map<String, String> hashes = new HashMap<String, String>();
        for (URL url : urls) {
            if (url != null) {
                String externalForm = url.toExternalForm();
                String hash = hashURL(url, externalForm);
                hashes.put(externalForm, hash);
            }
        }
        return hashes;
    }

    public synchronized Map<String, String> hashExternalForms(String[] externalForms) {
        Map<String, String> hashes = new HashMap<String, String>();
        for (String externalForm : externalForms) {
            if (externalForm != null) {
                try {
                    String hash = hashURL(new URL(externalForm), externalForm);
                    hashes.put(externalForm, hash);
                } catch (MalformedURLException ex) {
                    // Should not happen.
                }
            }
        }
        return hashes;
    }
    
    /**
     * Hashes system environment.
     * 
     * http://docs.oracle.com/javase/tutorial/essential/environment/sysprop.html
     */
    public String hashSystemEnv() {
        List<String> system = new ArrayList<String>();
        for (Entry<Object, Object> el : System.getProperties().entrySet()) {
            system.add(el.getKey() + " " + el.getValue());
        }

        Map<String, String> env = System.getenv();
        for (Entry<String, String> el : env.entrySet()) {
            system.add(el.getKey() + " " + el.getValue());
        }
        Collections.sort(system);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            DataOutputStream dos = new DataOutputStream(baos);
            for (String s : system) {
                dos.write(s.getBytes());
            }
        } catch (IOException ex) {
            // never
        }
        return hashByteArray(baos.toByteArray());
    }

    /**
     * Hashes string. This method is minor modification of String.hashCode().
     * 
     * @param string
     *            String to hash.
     * @return Hash of the string.
     */
    public static long hashString(String string) {
        long h = 1125899906842597L; // prime
        int len = string.length();

        for (int i = 0; i < len; i++) {
            h = 31 * h + string.charAt(i);
        }
        return h;
    }
    
    /**
     * Hashes file content. Note that the name must be spec (as defined in URL).
     */
    public synchronized String hashURL(String externalForm) {
        String hash = path2Hash.get(externalForm);
        if (hash != null) {
            return hash;
        }
        long start = System.nanoTime();
        boolean isComputed = true;
        hash = ERR_HASH;
        try {
            URL url = new URL(externalForm);
            byte[] bytes = readBytes(url);
            if (bytes != null) {
                String checksum;
                if (mIsSemanticHashing) {
                    String algorithm = mCRC32 != null ? Algorithm.CRC32.name() : mHashAlgorithm.getAlgorithm();
                    String key = externalForm + ' ' + algorithm + ' ' + sha256(bytes);
                    checksum = sBuildChecksums.get(key);
                    isComputed = checksum == null;
                    if (isComputed) {
                        checksum = contentChecksum(bytes);
                        sBuildChecksums.put(key, checksum);
                    }
                } else {
                    checksum = contentChecksum(bytes);
                }
                hash = recordChecksum(url, externalForm, bytes, checksum);
            }
        } catch (MalformedURLException e) {
            e.printStackTrace();
        }
        if (isComputed) {
            mComputedChecksums++;
        }
        mChecksumNanos += System.nanoTime() - start;
        return hash;
    }

    /**
     * Describes the checksums {@link #hashURL(String)} computed. Counts failed reads.
     * Excludes cache hits and contents reused from the build.
     */
    public synchronized String describeChecksums() {
        return "checksums computed: " + mComputedChecksums + " in "
                + TimeUnit.NANOSECONDS.toMillis(mChecksumNanos) + " ms";
    }

    /**
     * Closes the jars hashing opened, once a check ends.
     */
    public synchronized void closeJars() {
        for (JarFile jar : mOpenJars.values()) {
            FileUtil.closeAndIgnoreExceptions(jar);
        }
        mOpenJars.clear();
    }

    /**
     * Forgets the checksums of this build, once it ends.
     */
    public static void forgetBuildChecksums() {
        sBuildChecksums.clear();
    }

    /**
     * Set of supported algorithms.
     */
    public enum Algorithm {
        CRC32, MD5;

        public static Algorithm fromString(String text) {
            if (text != null) {
                for (Algorithm b : Algorithm.values()) {
                    if (text.equalsIgnoreCase(b.name())) {
                        return b;
                    }
                }
            }
            // Return default value.
            return CRC32;
        }
    }

    // INTERNAL
    
    /**
     * Hash resource at the given URL.
     */
    protected String hashURL(URL url, String externalForm) {
        if (url == null) return ERR_HASH;

        String hash = path2Hash.get(externalForm);
        if (hash != null) {
            return hash;
        }
        byte[] bytes = readBytes(url);
        if (bytes == null) {
            return ERR_HASH;
        }
        return recordChecksum(url, externalForm, bytes, contentChecksum(bytes));
    }

    private static String sha256(byte[] bytes) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform ships SHA-256", e);
        }
    }

    private byte[] readBytes(URL url) {
        try {
            return FileUtil.loadBytes(openStream(url));
        } catch (IOException e) {
            return null;
        }
    }

    private String contentChecksum(byte[] bytes) {
        if (mIsSemanticHashing) {
            return hashByteArray(BytecodeCleaner.removeDebugInfo(bytes));
        }
        // http://www.oracle.com/technetwork/articles/java/compress-1565076.html
        Checksum cksum = new Adler32();
        cksum.update(bytes, 0, bytes.length);
        return Long.toString(cksum.getValue());
    }

    private String recordChecksum(URL url, String externalForm, byte[] bytes, String checksum) {
        String className = null;
        if (mClassPath != null && externalForm.endsWith(".class")) {
            try {
                className = new ClassReader(bytes).getClassName();
            } catch (RuntimeException ex) {
                // ASM cannot read it: the content alone decides.
            }
        }
        // Dependencies recorded with other extensions become stale.
        String hash = mTrackedExtensions + checksum;
        if (className != null) {
            URL given = mClassPath.getResource(className + ".class");
            if (given == null) {
                hash = MISSING + hash;
            } else if (!isSame(url, given, hash)) {
                hash = ELSEWHERE + hash;
            }
        }
        path2Hash.put(externalForm, hash);
        return hash;
    }

    /** Compares whole jars, or classes when one is in a directory. */
    private boolean isSame(URL url, URL given, String hash) {
        if (given.toExternalForm().equals(url.toExternalForm())) {
            return true;
        }
        try {
            URLConnection connection = url.openConnection();
            URLConnection givenConnection = given.openConnection();
            if (connection instanceof JarURLConnection && givenConnection instanceof JarURLConnection) {
                URL jar = ((JarURLConnection) connection).getJarFileURL();
                URL givenJar = ((JarURLConnection) givenConnection).getJarFileURL();
                return hashURL(jar, jar.toExternalForm()).equals(hashURL(givenJar, givenJar.toExternalForm()));
            }
            return hash.equals(hashURL(given, given.toExternalForm()));
        } catch (IOException ex) {
            return false;
        }
    }

    private InputStream openStream(URL url) throws IOException {
        URLConnection connection = url.openConnection();
        if (!(connection instanceof JarURLConnection)) {
            return connection.getInputStream();
        }
        JarURLConnection jarConnection = (JarURLConnection) connection;
        String entryName = jarConnection.getEntryName();
        if (entryName == null) {
            throw new FileNotFoundException(url.toExternalForm());
        }
        String jarURL = jarConnection.getJarFileURL().toExternalForm();
        JarFile jar = mOpenJars.get(jarURL);
        if (jar == null) {
            // Java's shared cache keeps jars open until the JVM ends.
            jarConnection.setUseCaches(false);
            jar = jarConnection.getJarFile();
            mOpenJars.put(jarURL, jar);
        }
        ZipEntry entry = jar.getEntry(entryName);
        if (entry == null) {
            throw new FileNotFoundException(url.toExternalForm());
        }
        return jar.getInputStream(entry);
    }

    /**
     * Hashes content of all files. Note that each file name must be spec (as
     * defined in URL).
     */
    @SuppressWarnings("unused")
    private Map<String, String> hashFiles(String... fileNames) {
        Map<String, String> hashes = new HashMap<String, String>();
        for (int i = 0; i < fileNames.length; i++) {
            String hash = hashURL(fileNames[i]);
            hashes.put(fileNames[i], hash);
        }
        return hashes;
    }

    /**
     * Hashes byte array.
     * 
     * @return Hash of the given byte array.
     */
    protected String hashByteArray(byte[] data) {
        if (mCRC32 != null) {
            return hashCRC32(data);
        } else if (mHashAlgorithm != null) {
            return messageDigest(data);
        } else {
            // Default.
            return hashCRC32(data);
        }
    }

    private String hashCRC32(byte[] data) {
        mCRC32.reset();
        mCRC32.update(data);
        return Long.toString(mCRC32.getValue());
    }

    private String messageDigest(byte[] data) {
        mHashAlgorithm.reset();
        mHashAlgorithm.update(data);
        byte[] thedigest = mHashAlgorithm.digest(data);
        return Arrays.toString(thedigest).replaceAll("\\s+", "");
    }
    
    // MAIN

    public static void main(String[] args) {
        Hasher hashUtil = new Hasher(Algorithm.CRC32, true, "", null);
        String systemEnvHash = hashUtil.hashSystemEnv();
        System.out.println(systemEnvHash);
    }
}
