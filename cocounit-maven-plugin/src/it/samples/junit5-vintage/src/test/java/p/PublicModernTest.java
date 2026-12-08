package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

// Public, so the Vintage engine also asks JUnit 4 for a runner (none).
public class PublicModernTest {

    @Test
    public void test() {
        assertEquals(4, 2 + 2);
    }
}
