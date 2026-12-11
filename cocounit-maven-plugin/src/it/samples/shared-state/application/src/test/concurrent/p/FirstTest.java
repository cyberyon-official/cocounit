package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FirstTest {

    @Test
    void computes() throws InterruptedException {
        assertEquals(2, Builder.service(getClass()).compute());
    }
}
