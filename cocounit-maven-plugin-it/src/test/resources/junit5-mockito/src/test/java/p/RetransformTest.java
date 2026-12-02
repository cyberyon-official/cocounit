package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.instrument.Instrumentation;

import org.junit.jupiter.api.Test;

public class RetransformTest {
    // Agents, such as Mockito's inline mock maker, may retransform a
    // class several times.  (byte-buddy-agent comes with Mockito.)
    @Test
    public void retransformsTwice() throws Exception {
        Instrumentation instrumentation = (Instrumentation) Class.forName("net.bytebuddy.agent.ByteBuddyAgent")
            .getMethod("install").invoke(null);
        instrumentation.retransformClasses(Ticker.class);
        instrumentation.retransformClasses(Ticker.class);
        assertEquals(7, Ticker.tick());
    }
}
