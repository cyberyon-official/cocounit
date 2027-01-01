package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BSecondTest {

    @Test
    void usesA() {
        assertTrue(A.value() > 0);
    }
}
