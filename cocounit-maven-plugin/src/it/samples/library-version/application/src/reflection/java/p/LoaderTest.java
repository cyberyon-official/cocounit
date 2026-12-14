package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;

import org.junit.jupiter.api.Test;

class LoaderTest {

    @Test
    void greets() throws Exception {
        URL[] jar = { new File(System.getProperty("loadedJar")).toURI().toURL() };
        try (URLClassLoader loader = new URLClassLoader(jar, null)) {
            Class<?> greeter = loader.loadClass("lib.Greeter");
            assertEquals("Hello Bob!", greeter.getMethod("greet", String.class).invoke(null, "Bob"));
        }
    }
}
