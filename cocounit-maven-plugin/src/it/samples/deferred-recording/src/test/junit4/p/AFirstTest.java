package p;

import org.junit.Test;

public class AFirstTest {

    @Test
    public void holdsItsOwnSaveBack() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.holdBack("p.AFirstTest");
        }
    }
}
