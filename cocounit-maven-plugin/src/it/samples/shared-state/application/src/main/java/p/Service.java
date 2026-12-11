package p;

public class Service {

    private final int value;

    public Service() {
        value = B.value();
    }

    public int compute() {
        return value * 2;
    }
}
