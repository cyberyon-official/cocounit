package p;

import org.junit.jupiter.api.extension.Extension;

public class OtherTestCaller implements Extension {

    public OtherTestCaller() {
        new OtherTest().test();
    }
}
