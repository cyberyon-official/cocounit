package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

public class StaticMockTest {
    @Test
    public void mocksStaticMethod() {
        try (MockedStatic<Clock> clock = mockStatic(Clock.class)) {
            clock.when(Clock::hour).thenReturn(8);
            assertEquals(8, Clock.hour());
        }
        assertEquals(12, Clock.hour());
    }
}
