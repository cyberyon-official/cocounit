package p;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.ResourceLocksProvider;
import org.junit.platform.commons.support.AnnotationSupport;

@ResourceLock(providers = JUnitHelperLockedTest.SettingsLocks.class)
class JUnitHelperLockedTest {

    @Test
    void test() {
    }

    public static class SettingsLocks implements ResourceLocksProvider {

        public SettingsLocks() throws ClassNotFoundException {
            AnnotationSupport.isAnnotated(Class.forName("p.Settings"), Deprecated.class);
        }
    }
}
