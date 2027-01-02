package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class BSecondTest {

    @BeforeAll
    static void killTheJvm() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Runtime.getRuntime().halt(1);
        }
    }

    @Test
    void usesA() {
        assertTrue(A.value() > 0);
    }

    @Test
    void usesB() {
        assertTrue(B.value() > 0);
    }
}
