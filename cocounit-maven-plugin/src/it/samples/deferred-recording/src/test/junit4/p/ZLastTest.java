package p;

import org.junit.Test;

public class ZLastTest {

    @Test
    public void releasesTheSave() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.release();
        }
    }
}
