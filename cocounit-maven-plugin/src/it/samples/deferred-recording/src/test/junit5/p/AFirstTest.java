package p;

import org.junit.jupiter.api.Test;

class AFirstTest {

    @Test
    void holdsItsOwnSaveBack() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.holdBack("p.AFirstTest");
        }
    }
}
