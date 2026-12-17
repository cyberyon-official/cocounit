class D {
    static int v() {
        return 1;
    }
}

class Holder {
    static final int V = D.v();
}
