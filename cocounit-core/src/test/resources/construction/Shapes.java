class Reg {
    static int last;

    Reg(int v) {
        last = v;
    }
}

class Thrower {
    private static int calls;

    Thrower() {
        if (calls++ == 0) {
            throw new IllegalStateException("first call");
        }
    }
}

class Delegating {
    Delegating() {
        this(new Object());
    }

    Delegating(Object o) {
        o.hashCode();
    }
}

class Base {
    Base(Object o) {
    }
}

class SuperArgs extends Base {
    SuperArgs(boolean b) {
        super(b ? new StringBuilder("b") : new Object());
        hashCode();
    }
}

class Guarded {
    Guarded() {
        try {
            Integer.parseInt("x");
        } catch (NumberFormatException expected) {
            // Caught inside the constructor.
        }
    }
}

class Outer {
    class Inner {
    }

    Runnable anonymous() {
        return new Runnable() {
            public void run() {
            }
        };
    }
}
