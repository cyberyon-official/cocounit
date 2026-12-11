package p;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import lib.Cache;

/**
 * The class named by -Dbuilder builds; the other waits.
 */
final class Builder {

    private static final CountDownLatch BUILT = new CountDownLatch(1);

    private Builder() {
    }

    static Service service(Class<?> testClass) throws InterruptedException {
        if (testClass.getName().equals(System.getProperty("builder"))) {
            Service service = Cache.get("service", Service::new);
            BUILT.countDown();
            return service;
        }
        if (!BUILT.await(30, TimeUnit.SECONDS)) {
            throw new AssertionError("The builder never built the Service");
        }
        return Cache.get("service", Service::new);
    }
}
