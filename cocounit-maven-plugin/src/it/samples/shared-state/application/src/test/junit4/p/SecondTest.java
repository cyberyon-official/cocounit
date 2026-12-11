package p;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import lib.Cache;

public class SecondTest {

    @Test
    public void computes() {
        assertEquals(2, Cache.get("service", Service::new).compute());
    }
}
