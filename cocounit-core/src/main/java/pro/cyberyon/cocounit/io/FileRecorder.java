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

package pro.cyberyon.cocounit.io;

import java.io.File;
import java.io.FileDescriptor;
import java.net.InetAddress;
import java.security.Permission;

import pro.cyberyon.cocounit.data.DeferredRecorder;
import pro.cyberyon.cocounit.data.Storer;
import pro.cyberyon.cocounit.monitor.CoverageMonitor;
import pro.cyberyon.cocounit.research.Research;

/*
 * Considering to use for monitoring used files.
 */
@Research
public class FileRecorder extends SecurityManager {

    /** Name of this class */
    private static final String MY_NAME = FileRecorder.class.getCanonicalName();

    /** Extensions of the files to record */
    private final String[] mExtensions;

    /** Current working directory */
    private final String mCwd;

    /**
     * Constructor.
     * 
     * @param extensions
     *            Extensions of the files to record
     */
    public FileRecorder(String[] extensions) {
        this.mExtensions = extensions;
        this.mCwd = System.getProperty("user.dir");
    }

    @Override
    public void checkRead(String file) {
        recordFile(file);
    }

    @Override
    public void checkRead(String file, Object context) {
        recordFile(file);
    }

    private void recordFile(String file) {
        String aFile = isAbsolutePath(file) ? file : mCwd + "/" + file;
        if (isRelevant(aFile)) {
            // The monitor's own lookup reads are no test's dependency.
            if (!isOnStack(3, MY_NAME) && !isOnStack(0, Storer.class.getName())
                    && !isOnStack(0, CoverageMonitor.class.getName())
                    && !isOnStack(0, DeferredRecorder.class.getName())) {
                CoverageMonitor.addFileURL(new File(aFile));
            }
        }
    }

    @Override
    public void checkWrite(String file) {
        // Ignore for now. By ignoring files that are written, we need not worry
        // about closing streams and shutdown hooks.
    }

    // In the following methods we intentionally do nothing to save time for
    // creating Permission objects.

    @Override
    public void checkPermission(Permission perm) {
    }

    @Override
    public void checkPermission(Permission perm, Object context) {
    }

    @Override
    public void checkCreateClassLoader() {
    }

    @Override
    public void checkAccess(Thread t) {
    }

    @Override
    public void checkAccess(ThreadGroup g) {
    }

    @Override
    public void checkExit(int status) {
    }

    @Override
    public void checkExec(String cmd) {
    }

    @Override
    public void checkLink(String lib) {
    }

    @Override
    public void checkRead(FileDescriptor fd) {
    }

    @Override
    public void checkWrite(FileDescriptor fd) {
    }

    @Override
    public void checkDelete(String file) {
    }

    @Override
    public void checkConnect(String host, int port) {
    }

    @Override
    public void checkConnect(String host, int port, Object context) {
    }

    @Override
    public void checkListen(int port) {
    }

    @Override
    public void checkAccept(String host, int port) {
    }

    @Override
    public void checkMulticast(InetAddress maddr) {
    }

    @Override
    public void checkMulticast(InetAddress maddr, byte ttl) {
    }

    @Override
    public void checkPropertiesAccess() {
    }

    @Override
    public void checkPropertyAccess(String key) {
    }

    @Override
    public void checkPrintJobAccess() {
    }

    // keep for Java 8
    // @Override
    public void checkSystemClipboardAccess() {
    }

    // keep for Java 8
    // @Override
    public void checkAwtEventQueueAccess() {
    }

    @Override
    public void checkPackageAccess(String pkg) {
    }

    @Override
    public void checkPackageDefinition(String pkg) {
    }

    @Override
    public void checkSetFactory() {
    }

    // keep for Java 8
    // @Override
    public void checkMemberAccess(Class<?> clazz, int which) {
    }

    @Override
    public void checkSecurityAccess(String target) {
    }

    // INTERNAL

    /**
     * Checks if the given file/path is absolute path.
     * 
     * @param file
     *            File name to check
     * @return True if file name is absolute path, false otherwise
     */
    protected boolean isAbsolutePath(String file) {
        // On Windows, "\dir" is not absolute, but not relative to mCwd either.
        return new File(file).isAbsolute() || file.startsWith(File.separator);
    }

    /**
     * Determines if the file should be recorded based on the given
     * configuration. Note that additional filtering may happen in monitor(s),
     * e.g., temp files.
     * 
     * @param file
     *            File name to check
     * @return True if file should be recorded, false otherwise
     */
    protected boolean isRelevant(String file) {
        int dot = file.lastIndexOf('.');
        for (String extension : mExtensions) {
            if (file.substring(dot + 1).equalsIgnoreCase(extension)) {
                return true;
            }
        }
        return false;
    }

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
