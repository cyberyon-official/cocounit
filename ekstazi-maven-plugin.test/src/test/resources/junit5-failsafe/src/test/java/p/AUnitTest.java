package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AUnitTest {

    @Test
    void m() {
        assertTrue(new A().m() > 0);
    }
}
