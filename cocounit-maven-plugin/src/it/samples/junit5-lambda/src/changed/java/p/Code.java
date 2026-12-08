package p;

class Parent {
    static int f = 1;

    static int m() {
        return 1;
    }
}

class Child extends Parent {
    static int f = 2;

    static int m() {
        return 2;
    }
}

class Settings {
    static int value = 2;
}

class Held {
    int value() {
        return 2;
    }
}

class Holder {
    static Held shared = new Held();
    private static Held hidden = new Held();

    static class Nested {
        int value = hidden.value();
    }
}

interface Answer {
    int value();

    default int other() {
        return 2;
    }
}
