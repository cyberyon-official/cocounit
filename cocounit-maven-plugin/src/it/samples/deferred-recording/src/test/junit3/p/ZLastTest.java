package p;

import junit.framework.TestCase;

public class ZLastTest extends TestCase {

    public void testReleasesTheSave() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.release();
        }
    }
}
