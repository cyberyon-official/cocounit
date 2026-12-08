import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class CTest {
    private C mC;

    @BeforeEach
    void setUp() {
        mC = new C();
    }

    @Test
    void test() {
        int result = mC.m(5, 4);
        assertTrue(result > 0);
    }

    @Nested
    class Inner {
        @Test
        void test() {
            assertTrue(mC.m(3, 2) > 0);
        }
    }
}
