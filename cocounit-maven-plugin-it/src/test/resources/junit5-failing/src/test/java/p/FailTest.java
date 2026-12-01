package p;

import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;

class FailTest {

    @Test
    void pass() {
    }

    @Test
    void failure() {
        fail("Expected failure");
    }
}
