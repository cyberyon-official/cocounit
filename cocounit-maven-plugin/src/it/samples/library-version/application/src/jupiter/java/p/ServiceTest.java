package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import lib.Greeter;

class ServiceTest {

    @Test
    void greets() {
        assertEquals("Hello Bob!", Greeter.greet("Bob"));
    }

    @Test
    void adds() {
        assertEquals(2, Integer.sum(1, 1));
    }
}
