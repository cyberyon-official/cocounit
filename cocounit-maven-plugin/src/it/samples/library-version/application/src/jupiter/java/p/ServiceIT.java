package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import lib.Greeter;

class ServiceIT {

    @Test
    void greets() {
        assertEquals("Hello Bob!", Greeter.greet("Bob"));
    }
}
