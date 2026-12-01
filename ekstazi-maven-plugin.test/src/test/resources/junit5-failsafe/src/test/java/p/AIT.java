package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AIT {

    @Test
    void m() {
        assertTrue(new A().m() > 0);
    }

    @Test
    void mTwice() {
        assertTrue(new A().m() + new A().m() > 1);
    }
}
