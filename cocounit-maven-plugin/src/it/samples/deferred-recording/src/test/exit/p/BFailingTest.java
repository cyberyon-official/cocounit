package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BFailingTest {

    @Test
    void fails() {
        assertEquals(0, B.value());
    }
}
