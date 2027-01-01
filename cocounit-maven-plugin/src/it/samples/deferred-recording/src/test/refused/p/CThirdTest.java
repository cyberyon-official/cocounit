package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CThirdTest {

    @Test
    void usesB() {
        assertTrue(B.value() > 0);
    }
}
