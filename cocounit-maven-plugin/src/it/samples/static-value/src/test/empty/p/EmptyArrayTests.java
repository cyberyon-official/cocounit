package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class Codes {
    static final int[] EMPTY = {};

    final int[] codes;

    Codes(int code) {
        codes = code < 0 ? EMPTY : new int[1];
        codes[0] = code;
    }

    static int[] create() {
        if (D.v() < 0) {
            return EMPTY;
        }
        int[] codes = new int[1];
        codes[0] = D.v();
        return codes;
    }

    static int count(int... codes) {
        return codes.length;
    }
}

class Filled {
    static final int[] EMPTY = {};
    static final int[] VALUES = new int[1];
}

class Replaced {
    static int[] values = {};
}

class Announced {
    static final int[] EMPTY = {};

    static {
        System.out.println("Announced is initialized");
    }
}

class AHoldTest {
    static final Path UNRELATED_TEST_RAN = Paths.get("target", "unrelated-test-ran");

    @Test
    void test() throws Exception {
        if (!"2".equals(System.getProperty("forkCount"))) {
            return;
        }
        try (WatchService watcher = FileSystems.getDefault().newWatchService()) {
            UNRELATED_TEST_RAN.getParent().register(watcher, StandardWatchEventKinds.ENTRY_CREATE);
            while (!Files.exists(UNRELATED_TEST_RAN)) {
                WatchKey key = watcher.poll(60, TimeUnit.SECONDS);
                assertNotNull(key, "UnrelatedTest never ran");
                key.pollEvents();
                key.reset();
            }
        }
    }
}

class BTest {
    @Test
    void test() {
        // First: nothing else has touched D yet.
        Replaced.values = new int[1];
        storeInReplaced();
        // The filling branch first: Codes is not initialized yet.
        assertEquals(1, createBesideCodes(true).length);
        assertEquals(0, createBesideCodes(false).length);
        assertEquals(1, Codes.create().length);
        assertEquals(1, new Codes(D.v()).codes.length);
        storeInFilled();
        assertEquals(1, createBesideAnnounced().length);
    }

    private static void storeInReplaced() {
        Replaced.values[0] = D.v();
    }

    private static int[] createBesideCodes(boolean isFilled) {
        if (!isFilled) {
            return Codes.EMPTY;
        }
        int[] codes = new int[1];
        codes[0] = D.v();
        return codes;
    }

    private static void storeInFilled() {
        int[] target = D.v() < 0 ? Filled.EMPTY : Filled.VALUES;
        target[0] = D.v();
    }

    private static int[] createBesideAnnounced() {
        if (D.v() < 0) {
            return Announced.EMPTY;
        }
        int[] codes = new int[1];
        codes[0] = D.v();
        return codes;
    }
}

class CFilledTest {
    @Test
    void test() {
        assertEquals(1, Filled.VALUES[0]);
    }
}

class CReplacedTest {
    @Test
    void test() {
        assertEquals(1, Replaced.values[0]);
    }
}

class UnrelatedTest {
    @Test
    void test() throws Exception {
        assertEquals(1, Codes.count(1));
        Files.write(AHoldTest.UNRELATED_TEST_RAN, new byte[0]);
    }
}
