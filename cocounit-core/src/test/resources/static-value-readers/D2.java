class D {
    static int v() {
        return 2;
    }
}

class Holder {
    static final int V = D.v();
}
