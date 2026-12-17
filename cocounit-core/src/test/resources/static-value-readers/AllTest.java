import org.junit.runner.RunWith;
import org.junit.runners.Suite;
import org.junit.runners.Suite.SuiteClasses;

@RunWith(Suite.class)
@SuiteClasses({
    ComputeTest.class,
    FirstReaderTest.class,
    SecondReaderTest.class,
})
public class AllTest {
}
