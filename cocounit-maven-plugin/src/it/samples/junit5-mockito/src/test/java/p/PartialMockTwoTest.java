package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

public class PartialMockTwoTest {
    // Created without running a constructor; the test only calls a
    // real (instance) method of the mocked class.
    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private Calculator calculator;

    @Test
    public void callsRealMethod() throws Exception {
        try (AutoCloseable mocks = MockitoAnnotations.openMocks(this)) {
            assertEquals(4, calculator.twice(2));
            // Real method inherited from a superclass.
            assertEquals(3, calculator.plusOne(2));
        }
    }
}
