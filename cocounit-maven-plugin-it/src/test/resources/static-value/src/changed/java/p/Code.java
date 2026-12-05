package p;

class D {
    static int v() {
        return 0;
    }
}

class Holder {
    static final int V = D.v();
}

class Lazy {
    private static Integer value;

    static int get() {
        if (value == null) {
            value = 1;
        }
        return value;
    }
}
