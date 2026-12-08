package p;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

/**
 * Makes two test classes run at the same time (if both run).
 */
final class Rendezvous {

    private static final CyclicBarrier BARRIER = new CyclicBarrier(2);

    private Rendezvous() {
    }

    static void meet() {
        try {
            BARRIER.await(5, TimeUnit.SECONDS);
        } catch (Exception ex) {
            // The other class does not run (e.g., not selected).
        }
    }
}
