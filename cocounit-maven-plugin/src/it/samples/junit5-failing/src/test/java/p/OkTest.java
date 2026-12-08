package p;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

class OkTest {

    @Test
    void pass() {
    }

    // Aborted tests (failed assumptions) are not failures.
    @Test
    void aborted() {
        assumeTrue(false);
    }
}
