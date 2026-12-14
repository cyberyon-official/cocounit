package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import lib.Same;

class SameTest {

    @Test
    void isOne() {
        assertEquals(1, Same.one());
    }
}
