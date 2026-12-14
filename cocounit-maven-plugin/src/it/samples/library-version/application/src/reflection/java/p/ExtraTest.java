package p;

import org.junit.jupiter.api.Test;

class ExtraTest {

    @Test
    void loads() throws ClassNotFoundException {
        Class.forName("lib.Extra");
    }
}
