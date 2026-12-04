package p;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock(providers = SettingsLocks.class)
class LockedTest {

    @Test
    void test() {
    }
}
