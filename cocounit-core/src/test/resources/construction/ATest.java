import org.junit.Assert;
import org.junit.Test;

public class ATest {
    @Test
    public void test() {
        try {
            new Thrower();
            Assert.fail();
        } catch (IllegalStateException expected) {
            // Only the first construction throws.
        }
        new Delegating();
        new SuperArgs(true);
        new Guarded();
        new Outer().new Inner();
        new Outer().anonymous().run();
        Assert.assertTrue(D.v() > 0);
    }
}
