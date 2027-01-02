package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MethodsTest {

    @Test
    void usesA() {
        assertTrue(A.value() > 0);
    }

    @Test
    void usesB() {
        assertTrue(B.value() > 0);
    }
}
