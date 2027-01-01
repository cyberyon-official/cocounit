package p;

import org.junit.jupiter.api.Test;

class AFirstTest {

    @Test
    void refusesItsOwnSave() throws Exception {
        if (Boolean.getBoolean("refuse")) {
            Database.refuse("p.AFirstTest");
        }
    }
}
