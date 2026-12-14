package p;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import lib.Greeter;

public class ServiceTest {

    @Test
    public void greets() {
        assertEquals("Hello Bob!", Greeter.greet("Bob"));
    }
}
