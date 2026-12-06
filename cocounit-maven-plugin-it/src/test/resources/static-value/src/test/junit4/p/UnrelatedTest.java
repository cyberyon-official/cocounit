package p;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UnrelatedTest {
    @Test
    public void test() {
        assertEquals(1, Lazy.get());
    }
}
