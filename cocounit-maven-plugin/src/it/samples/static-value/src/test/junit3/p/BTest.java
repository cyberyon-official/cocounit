package p;

import junit.framework.TestCase;

public class BTest extends TestCase {
    public void test() {
        System.out.println(Holder.V + Lazy.get());
    }
}
