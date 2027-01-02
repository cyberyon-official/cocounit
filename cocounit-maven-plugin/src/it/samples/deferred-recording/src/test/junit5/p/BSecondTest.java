package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BSecondTest {

    @Test
    void runsBeforeTheFirstRecordIsSaved() throws Exception {
        boolean isSaved = Database.countDependencies("p.AFirstTest") > 0;
        assertEquals(!Boolean.getBoolean("hold"), isSaved);
    }
}
