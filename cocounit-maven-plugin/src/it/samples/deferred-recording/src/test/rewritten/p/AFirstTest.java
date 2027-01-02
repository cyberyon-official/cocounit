package p;

import org.junit.jupiter.api.Test;

class AFirstTest {

    @Test
    void holdsItsOwnSaveBack() throws Exception {
        Database.holdBack("p.AFirstTest");
    }
}
