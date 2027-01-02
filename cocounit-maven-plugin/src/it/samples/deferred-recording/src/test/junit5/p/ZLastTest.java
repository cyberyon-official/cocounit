package p;

import org.junit.jupiter.api.Test;

class ZLastTest {

    @Test
    void releasesTheSave() throws Exception {
        if (Boolean.getBoolean("hold")) {
            Database.release();
        }
    }
}
