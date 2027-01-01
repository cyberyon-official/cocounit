package p;

import junit.framework.TestCase;

public class BSecondTest extends TestCase {

    public void testRunsBeforeTheFirstRecordIsSaved() throws Exception {
        boolean isSaved = Database.countDependencies("p.AFirstTest") > 0;
        assertEquals(!Boolean.getBoolean("hold"), isSaved);
    }
}
