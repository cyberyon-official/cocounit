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

package pro.cyberyon.cocounit.data;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import pro.cyberyon.cocounit.log.Log;

/**
 * Saves the records of test classes in the background, one at a time.
 */
public final class DeferredRecorder {

    static final int MAX_WAITING_RECORDS = 32;

    /** Fair: tests still running at exit would overtake the hook. */
    private final Semaphore mFreePlaces = new Semaphore(MAX_WAITING_RECORDS, true);

    private final ThreadPoolExecutor mWriter = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>(), task -> {
                Thread thread = new Thread(task, "cocounit-recorder");
                thread.setDaemon(true);
                return thread;
            });

    /** Test class to its last record */
    private final Map<String, CompletableFuture<Void>> mLastRecords =
            new ConcurrentHashMap<String, CompletableFuture<Void>>();

    public DeferredRecorder() {
        // Started later, the thread would inherit from a test class.
        mWriter.prestartCoreThread();
        Runtime.getRuntime().addShutdownHook(new Thread(
                () -> mFreePlaces.acquireUninterruptibly(MAX_WAITING_RECORDS)));
    }

    /**
     * Queues the record of a test class.
     * Waits, uninterruptibly, while {@link #MAX_WAITING_RECORDS} have not ended.
     */
    public void submit(String className, Runnable record) {
        mFreePlaces.acquireUninterruptibly();
        mLastRecords.compute(className, (name, previous) -> CompletableFuture.runAsync(() -> {
            try {
                record.run();
            } catch (Throwable ex) {
                Log.w("Cocounit could not record " + className + ", whose earlier record stays: " + ex);
            } finally {
                mFreePlaces.release();
            }
        }, mWriter));
    }

    /**
     * Returns once every record queued for the test class has ended.
     */
    public void await(String className) {
        CompletableFuture<Void> last = mLastRecords.get(className);
        if (last != null) {
            last.join();
        }
    }
}
