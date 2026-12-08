package p;

import org.junit.Test;

public class BTest {
    @Test
    public void test() {
        System.out.println(Holder.V + Lazy.get());
    }
}
