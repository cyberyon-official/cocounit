package p;

import org.junit.jupiter.api.Test;

class CallingTest extends OtherTest {

    @Override
    @Test
    void test() {
        new LimitedTest().test();
    }
}
