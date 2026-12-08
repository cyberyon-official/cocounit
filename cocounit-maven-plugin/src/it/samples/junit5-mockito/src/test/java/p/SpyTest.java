package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

public class SpyTest {
    @Test
    public void spiesRealObject() {
        Counter counter = spy(new Counter());
        when(counter.step()).thenReturn(10);
        assertEquals(10, counter.step());
        assertEquals(1, counter.next());
    }
}
