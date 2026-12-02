package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MTest {

    @Test
    void usesA() {
        assertTrue(A.value() > 0);
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2 })
    void usesB(int factor) {
        assertEquals(2 * factor, B.value() * factor);
    }

    @Test
    void usesNothing() {
        assertEquals(2, 1 + 1);
    }

    @Nested
    class Inner {
        @Test
        void usesAToo() {
            assertTrue(A.value() < 100);
        }
    }
}
