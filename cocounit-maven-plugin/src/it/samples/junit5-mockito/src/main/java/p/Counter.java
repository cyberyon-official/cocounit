package p;

public class Counter {
    private int count;

    public int next() {
        return ++count;
    }

    public int step() {
        return 1;
    }
}
