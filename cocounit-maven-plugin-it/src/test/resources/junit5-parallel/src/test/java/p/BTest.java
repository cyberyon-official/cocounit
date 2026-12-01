package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BTest {

    @Test
    void value() {
        Rendezvous.meet();
        assertEquals(2, B.value());
    }
}
