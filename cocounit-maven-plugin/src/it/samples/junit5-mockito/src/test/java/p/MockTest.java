package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

public class MockTest {
    // Greeter is final: only the inline mock maker can mock it.
    @Test
    public void mocksFinalClass() {
        Greeter greeter = mock(Greeter.class);
        when(greeter.greet("Bob")).thenReturn("Hi Bob");
        assertEquals("Hi Bob!", new Service(greeter).welcome("Bob"));
        verify(greeter).greet("Bob");
    }
}
