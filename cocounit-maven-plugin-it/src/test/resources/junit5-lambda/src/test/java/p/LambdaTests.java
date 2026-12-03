package p;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AlreadyInitializedTest {
    @Test
    void test() {
        assertTrue(Settings.value + Holder.shared.value() > 0);
    }
}

class InheritedMethodTest {
    @Test
    void test() {
        assertTrue(() -> Child.m() > 0);
    }
}

class InheritedFieldTest {
    @Test
    void test() {
        assertTrue(() -> Child.f > 0);
    }
}

class InitializedFieldTest {
    @Test
    void test() {
        assertTrue(() -> Settings.value > 0);
    }
}

class HeldObjectTest {
    @Test
    void test() {
        assertTrue(() -> Holder.shared.value() > 0);
    }
}

class DefaultMethodTest {
    @Test
    void test() {
        Answer answer = () -> 1;
        assertTrue(() -> answer.other() > 0);
    }
}

class ClassLiteralTest {
    @Test
    void test() {
        assertTrue(() -> String.valueOf(Child.class).length() > 0);
    }
}

class ReflectionTest {
    @Test
    void test() {
        assertDoesNotThrow(() -> Class.forName("p.Child").getDeclaredMethods());
    }
}

class NestedAccessorTest {
    @Test
    void test() {
        assertTrue(new Holder.Nested().value > 0);
    }
}

class UnchangedTest {
    @Test
    void test() {
        assertTrue(Parent.m() > 0);
    }
}
