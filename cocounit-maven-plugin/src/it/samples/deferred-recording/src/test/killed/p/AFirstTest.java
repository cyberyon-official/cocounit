package p;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AFirstTest {

    @BeforeAll
    static void holdItsOwnSaveBack() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.holdBack("p.AFirstTest");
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
