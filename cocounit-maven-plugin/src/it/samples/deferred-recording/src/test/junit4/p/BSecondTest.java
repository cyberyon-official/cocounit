package p;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BSecondTest {

    @Test
    public void runsBeforeTheFirstRecordIsSaved() throws Exception {
        boolean isSaved = Database.countDependencies("p.AFirstTest") > 0;
        assertEquals(!Boolean.getBoolean("hold"), isSaved);
    }
}
