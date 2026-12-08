package p;

import junit.framework.TestCase;

public class UnrelatedTest extends TestCase {
    public void test() {
        assertEquals(1, Lazy.get());
    }
}
