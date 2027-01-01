package p;

import junit.framework.TestCase;

public class AFirstTest extends TestCase {

    public void testHoldsItsOwnSaveBack() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.holdBack("p.AFirstTest");
        }
    }
}
