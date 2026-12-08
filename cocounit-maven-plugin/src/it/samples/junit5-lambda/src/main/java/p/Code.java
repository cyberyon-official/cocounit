package p;

class Parent {
    static int f = 1;

    static int m() {
        return 1;
    }
}

class Child extends Parent {
}

class Settings {
    static int value = 1;
}

class Held {
    int value() {
        return 1;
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
        return 1;
    }
}
