import org.junit.Test;

public class TwiceTest {

    private static int runs;

    @Test
    public void test() {
        if (runs++ == 0) {
            new FirstRun();
        } else {
            new SecondRun();
        }
    }
}
