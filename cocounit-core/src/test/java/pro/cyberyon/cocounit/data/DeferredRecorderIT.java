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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DeferredRecorderIT {

    /** Only ends a run that hangs. */
    private static final Duration HANG = Duration.ofMinutes(1);

    private final DeferredRecorder recorder = new DeferredRecorder();

    @Test
    public void theTestThreadWaitsOnceTheLimitIsReachedAndNoRecordIsDropped() {
        int limit = DeferredRecorder.MAX_WAITING_RECORDS;
        CountDownLatch isReleased = new CountDownLatch(1);
        List<String> events = Collections.synchronizedList(new ArrayList<String>());
        List<String> expected = new ArrayList<String>();
        AtomicBoolean isInterrupted = new AtomicBoolean();
        CountDownLatch isInterruptSet = new CountDownLatch(1);
        Thread testThread = new Thread(() -> {
            Thread.currentThread().interrupt();
            isInterruptSet.countDown();
            recorder.submit("p.LastTest", () -> events.add("record " + limit));
            isInterrupted.set(Thread.currentThread().isInterrupted());
        });
        try {
            Assertions.assertTimeoutPreemptively(HANG, () -> {
                for (int i = 0; i < limit; i++) {
                    String event = "record " + i;
                    expected.add(event);
                    recorder.submit("p.Test" + i, () -> {
                        awaitUninterruptibly(isReleased);
                        events.add(event);
                    });
                }
                testThread.start();
                isInterruptSet.await();
                // A pending interrupt ends the first wait at once: read it before the state.
                while ((testThread.isInterrupted() || testThread.getState() != Thread.State.WAITING)
                        && testThread.getState() != Thread.State.TERMINATED) {
                    Thread.yield();
                }

                Assertions.assertEquals(Thread.State.WAITING, testThread.getState(), "over the limit");
                Assertions.assertEquals(new ArrayList<String>(), events);

                isReleased.countDown();
                testThread.join();
                recorder.await("p.LastTest");
            });
        } finally {
            // A record still blocked would hang this JVM's exit.
            isReleased.countDown();
        }

        expected.add("record " + limit);
        Assertions.assertEquals(expected, events);
        Assertions.assertTrue(isInterrupted.get(), "the test's interrupt is lost");
    }

    @Test
    public void aSaveThatThrowsStopsNeitherTheNextOneNorTheWait() {
        AtomicBoolean isNextSaved = new AtomicBoolean();

        Assertions.assertTimeoutPreemptively(HANG, () -> {
            recorder.submit("p.ATest", () -> {
                throw new AssertionError("expected by this test");
            });
            recorder.submit("p.BTest", () -> isNextSaved.set(true));
            recorder.await("p.ATest");
            recorder.await("p.BTest");
        });

        Assertions.assertTrue(isNextSaved.get());
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        while (true) {
            try {
                latch.await();
                return;
            } catch (InterruptedException ex) {
                // Only the release ends this wait.
            }
        }
    }
}
