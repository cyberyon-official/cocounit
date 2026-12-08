package p;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

class AlreadyCreatedTest {
    @Test
    void test() {
        Holder.task.run();
        assertNotNull(Holder.item);
        assertTrue(Shape.unit().sides() + Color.RED.code() > 0);
    }
}

class ClassCallTest {
    @Test
    void test() {
        assertTrue(new DirectGreeting().length() > 0);
    }
}

class AbstractSuperclassCallTest {
    @Test
    void test() {
        AbstractGreeting greeting = new ConcreteGreeting();
        assertTrue(greeting.length() > 0);
    }
}

class InnerCallTest {
    @Test
    void test() {
        assertTrue(new InnerCallGreeting().callLength() > 0);
    }
}

class SuperCallTest {
    @Test
    void test() {
        assertTrue(new SuperCallGreeting().length() > 0);
    }
}

class ChildInterfaceCallTest {
    @Test
    void test() {
        ChildGreeting greeting = new ChildGreetingImpl();
        assertTrue(greeting.length() > 0);
    }
}

class OverridingChildTest {
    @Test
    void test() {
        Price price = new OverriddenPrice();
        assertTrue(price.amount() > 0);
    }
}

class GainedParentTest {
    @Test
    void test() {
        Price price = new GainedPrice();
        assertTrue(price.amount() > 0);
    }
}

class InstanceofTest {
    @Test
    void test() {
        Object letter = new Letter();
        assertTrue(letter instanceof Marker || letter instanceof Letter);
    }
}

class CastTest {
    @Test
    void test() {
        Object letter = new Letter();
        try {
            assertNotNull((Marker) letter);
        } catch (ClassCastException beforeChange) {
            assertNotNull(letter);
        }
    }
}

class IsInstanceTest {
    @Test
    void test() {
        Object letter = new Letter();
        assertTrue(Marker.class.isInstance(letter) || letter instanceof Letter);
    }
}

class ArrayStoreTest {
    @Test
    void test() {
        Object[] markers = new Marker[1];
        try {
            markers[0] = new Letter();
            assertNotNull(markers[0]);
        } catch (ArrayStoreException beforeChange) {
            assertNotNull(markers);
        }
    }
}

class HeldMethodTest {
    @Test
    void test() {
        Holder.task.run();
    }
}

class HeldInterfaceTest {
    @Test
    void test() {
        assertTrue(Holder.item instanceof Marker || Holder.item != null);
    }
}

class HeldProxyTest {
    @Test
    void test() {
        assertTrue(Holder.service instanceof Marker || Holder.service != null);
    }
}

class HeldInOwnClassTest {
    @Test
    void test() {
        assertTrue(Shape.unit().sides() > 0);
    }
}

class EnumConstantTest {
    @Test
    void test() {
        assertTrue(Color.RED.code() > 0);
    }
}

class EnumSetTest {
    @Test
    void test() {
        for (Color color : EnumSet.allOf(Color.class)) {
            assertTrue(color.code() > 0);
        }
    }
}

class UnchangedTest {
    @Test
    void test() {
        assertTrue(new StableImpl().value() > 0);
    }
}
