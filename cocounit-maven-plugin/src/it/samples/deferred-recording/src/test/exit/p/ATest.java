package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ATest {

    @Test
    void usesA() {
        assertTrue(A.value() > 0);
    }
}
