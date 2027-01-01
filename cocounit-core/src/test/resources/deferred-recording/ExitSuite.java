import org.junit.runner.RunWith;
import org.junit.runners.Suite;

@RunWith(Suite.class)
@Suite.SuiteClasses({ FirstTest.class, TwiceTest.class, RecordedTest.class, ExitTest.class })
public class ExitSuite {
}
