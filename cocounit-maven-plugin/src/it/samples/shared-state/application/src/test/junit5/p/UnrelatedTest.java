package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class UnrelatedTest {

    @Test
    void adds() {
        assertEquals(2, Integer.sum(1, 1));
    }
}
