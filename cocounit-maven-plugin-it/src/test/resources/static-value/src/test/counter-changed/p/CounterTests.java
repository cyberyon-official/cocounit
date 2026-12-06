package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class Counted {
    private static int count;

    final int id;

    Counted() {
        id = count++;
    }
}

class EarlierTest {
    @Test
    void test() {
        assertTrue(new Counted().id != -1);
    }
}

class LaterTest {
    @Test
    void test() {
        assertTrue(new Counted().id >= 0);
    }
}
