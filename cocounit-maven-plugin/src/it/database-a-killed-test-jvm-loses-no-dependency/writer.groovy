// A JVM killed while it saves the dependencies of DriverTest: exits 42.
import java.util.stream.IntStream

import pro.cyberyon.cocounit.data.RegData
import pro.cyberyon.cocounit.data.Storer

def dependencies = new AbstractSet<RegData>() {
    int size() {
        30000
    }

    Iterator<RegData> iterator() {
        IntStream.rangeClosed(1, size()).mapToObj { int i ->
            if (i == size()) {
                Runtime.getRuntime().halt(42)
            }
            new RegData('file:/p/Dependency' + i + '.class', '1')
        }.iterator()
    }
}
new Storer(new File(args[0])).save('p.DriverTest', '', dependencies)
