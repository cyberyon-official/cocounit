package p;

public class Service {
    private final Greeter greeter;

    public Service(Greeter greeter) {
        this.greeter = greeter;
    }

    public String welcome(String name) {
        return greeter.greet(name) + "!";
    }
}
