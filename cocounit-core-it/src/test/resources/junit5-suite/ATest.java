import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class ATest {
    @Test
    public void test() {
        assertEquals(3, Math.abs(new C().m(3, 0)));
    }
}
