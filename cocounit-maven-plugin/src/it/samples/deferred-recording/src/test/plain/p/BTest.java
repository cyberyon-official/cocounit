package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BTest {

    @Test
    void usesB() {
        assertTrue(B.value() > 0);
    }
}
