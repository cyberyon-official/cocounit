package p;

import junit.framework.TestCase;

import lib.Greeter;

public class ServiceThreeTest extends TestCase {

    public void testGreets() {
        assertEquals("Hello Bob!", Greeter.greet("Bob"));
    }
}
