package p;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;

class BTest {
    @Test
    void test() throws Exception {
        int value = D.v();
        System.out.println(Holder.V + Lazy.get() + Cached.get() + Other.W);
        new Child();
        Provided.set(value);

        assertThrows(IllegalStateException.class, Failed::get);
        Failed.set(value);

        Thread thread = new Thread(Threaded::run);
        thread.start();
        Threaded.RUNNING.await();
        Threaded.set(value);
        Threaded.WRITTEN.countDown();
        thread.join();
    }
}

class CTest {
    @Test
    void test() {
        assertEquals(1, Holder.V);
    }
}

class Cached {
    private static Integer value;

    static int get() {
        if (value == null) {
            value = D.v();
        }
        return value;
    }
}

class CachedTest {
    @Test
    void test() {
        assertEquals(1, Cached.get());
    }
}

class Other {
    static final int W = D.v();
}

class Chained {
    static final int V = Other.W;
}

class ChainedTest {
    @Test
    void test() {
        assertEquals(1, Chained.V);
    }
}

class Failed {
    private static Integer value;

    static int get() {
        if (value == null) {
            value = load();
        }
        return value;
    }

    private static Integer load() {
        throw new IllegalStateException("No value");
    }

    static void set(int newValue) {
        value = newValue;
    }
}

class FailedTest {
    @Test
    void test() {
        assertEquals(1, Failed.get());
    }
}

class Parent {
    static int value;
}

class Child extends Parent {
    static {
        value = D.v();
    }
}

class InheritedTest {
    @Test
    void test() {
        assertEquals(1, Parent.value);
    }
}

class OnlyMethods {
    static final int V = D.v();
}

class MethodsTest {
    @Test
    void first() {
        assertEquals(1, OnlyMethods.V);
    }

    @Test
    void second() {
        assertEquals(1, OnlyMethods.V);
    }
}

class Provided {
    private static int value;

    static void set(int newValue) {
        value = newValue;
    }

    static int get() {
        return value;
    }
}

class ProvidedTest {
    @Test
    void test() {
        assertEquals(1, Provided.get());
    }
}

class Threaded {
    static final CountDownLatch RUNNING = new CountDownLatch(1);
    static final CountDownLatch WRITTEN = new CountDownLatch(1);

    private static int value;
    private static boolean isDone;

    static void run() {
        RUNNING.countDown();
        try {
            WRITTEN.await();
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
        isDone = true;
    }

    static void set(int newValue) {
        value = newValue;
    }

    static int get() {
        return value;
    }
}

class ThreadTest {
    @Test
    void test() {
        assertEquals(1, Threaded.get());
    }
}

class UnrelatedTest {
    @Test
    void test() {
        assertEquals(1, Lazy.get());
    }
}
