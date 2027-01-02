import static org.junit.Assert.assertFalse;

import java.io.File;

import org.junit.Test;

import pro.cyberyon.cocounit.Cocounit;
import pro.cyberyon.cocounit.data.Storer;

public class SecondTest {

    @Test
    public void runsUntilTheFirstRecordIsSaved() {
        // It first waits for the record of FirstTest.
        Cocounit.inst().loadTestDependencyURLs("FirstTest");

        Storer storer = new Storer(new File(".cocounit"));
        assertFalse("the record of FirstTest is not saved", storer.load("FirstTest", "").isEmpty());
    }
}
