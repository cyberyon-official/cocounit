import org.junit.AfterClass;
import org.junit.Test;

public class ExitTest {

    @Test
    public void test() {
    }

    @AfterClass
    public static void exit() {
        System.exit(3);
    }
}
