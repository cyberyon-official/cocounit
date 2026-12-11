package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import lib.Cache;

class SecondTest {

    @Test
    void computes() {
        assertEquals(2, Cache.get("service", Service::new).compute());
    }
}
