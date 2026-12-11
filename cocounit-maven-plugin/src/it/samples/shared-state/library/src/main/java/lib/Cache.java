package lib;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Keeps objects across test classes, like a context cache.
 */
public final class Cache {

    private static final Map<String, Object> VALUES = new ConcurrentHashMap<String, Object>();

    private Cache() {
    }

    @SuppressWarnings("unchecked")
    public static <T> T get(String key, Supplier<T> factory) {
        return (T) VALUES.computeIfAbsent(key, k -> factory.get());
    }
}
