package p;

import java.lang.reflect.Proxy;

interface Greeting {
    default int length() {
        return 1;
    }
}

class DirectGreeting implements Greeting {
}

abstract class AbstractGreeting implements Greeting {
}

class ConcreteGreeting extends AbstractGreeting {
}

class InnerCallGreeting implements Greeting {
    int callLength() {
        return length();
    }
}

class SuperCallGreeting implements Greeting {
    @Override
    public int length() {
        return Greeting.super.length();
    }
}

interface ChildGreeting extends Greeting {
}

class ChildGreetingImpl implements ChildGreeting {
}

interface Price {
    default int amount() {
        return 1;
    }
}

interface DiscountPrice extends Price {
    @Override
    default int amount() {
        return 2;
    }
}

interface OverridingPrice extends Price {
}

class OverriddenPrice implements OverridingPrice {
}

interface GainingPrice extends Price {
}

class GainedPrice implements GainingPrice {
}

interface Marker {
}

interface Document {
}

class Letter implements Document {
}

class Task implements Runnable {
    int runs;

    @Override
    public void run() {
        runs += 1;
    }
}

class HeldTask extends Task {
}

class Item {
}

class HeldItem extends Item {
}

class Services {
    // Public: the JDK then puts the proxy in its own package.
    public interface Service {
    }
}

class Holder {
    static Runnable task = new HeldTask();
    static Object item = new HeldItem();
    static Object service = Proxy.newProxyInstance(Holder.class.getClassLoader(),
            new Class<?>[] { Services.Service.class }, (proxy, method, args) -> null);
}

class Shape {
    private static Shape unit = new Square();

    static Shape unit() {
        return unit;
    }

    int sides() {
        return 1;
    }
}

class Polygon extends Shape {
    @Override
    int sides() {
        return 3;
    }
}

class Square extends Polygon {
}

interface Coded {
    default int code() {
        return 1;
    }
}

enum Color implements Coded {
    RED
}

interface Stable {
    default int value() {
        return 1;
    }
}

class StableImpl implements Stable {
}
