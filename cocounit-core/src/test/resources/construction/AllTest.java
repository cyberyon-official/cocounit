import org.junit.runner.RunWith;
import org.junit.runners.Suite;
import org.junit.runners.Suite.SuiteClasses;

@RunWith(Suite.class)
@SuiteClasses({
    ATest.class,
    BTest.class,
    WriterTest.class,
    ReaderTest.class,
})
public class AllTest {
}
