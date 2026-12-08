package p;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock(providers = org.junit.mine.SettingsLocks.class)
class JUnitPackageLockedTest {

    @Test
    void test() {
    }
}
