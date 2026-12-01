package p;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Extension instantiated by Jupiter when it prepares the test class
 * (before the class starts); Settings is used only here.
 */
public class Limit implements BeforeEachCallback {

    private final int mMax = Settings.max();

    @Override
    public void beforeEach(ExtensionContext context) {
        if (mMax <= 0) {
            throw new IllegalStateException("No limit");
        }
    }
}
