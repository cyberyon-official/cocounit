package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ATest {

    @Test
    void positive() {
        assertTrue(A.value() > 0);
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2 })
    void lessThanBound(int bound) {
        assertTrue(A.value() < bound + 100);
    }
}
