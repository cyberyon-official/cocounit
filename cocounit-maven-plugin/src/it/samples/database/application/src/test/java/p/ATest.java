package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ATest {

    @Test
    void positive() {
        assertTrue(Shared.value() > 0);
    }
}
