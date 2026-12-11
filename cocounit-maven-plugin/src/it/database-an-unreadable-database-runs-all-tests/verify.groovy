evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def url = 'jdbc:h2:file:' + new File(project, 'cocounit').path
def warnings = { String output -> output.split('WARNING: Cocounit', -1).length - 1 }
def checkRebuilt = {
    def output = step(project, 0, 5, 'clean', 'test')
    assert warnings(output) == 1: output
    step(project, 0, 0, 'clean', 'test')
}
def first = step(project, 0, 5, 'clean', 'test')
assert first.contains('no dependencies collected yet, all tests are run'): first

new RandomAccessFile(database, 'rw').withCloseable { file ->
    byte[] garbage = new byte[(int) (file.length() - 8192)]
    Arrays.fill(garbage, (byte) 0x5A)
    file.seek(8192)
    file.write(garbage)
}
checkRebuilt()

new RandomAccessFile(database, 'rw').withCloseable { file -> file.setLength(4096) }
checkRebuilt()

// Its parent never delegates to the H2 of this script.
def oldH2 = new File(localRepositoryPath, 'com/h2database/h2/2.1.214/h2-2.1.214.jar')
assert oldH2.exists()
assert database.delete()
// On Java 8 that loader is the bootstrap one, null: the cast picks the constructor.
def oldLoader = new URLClassLoader([oldH2.toURI().toURL()] as URL[], (ClassLoader) java.sql.Driver.classLoader)
def oldDriver = oldLoader.loadClass('org.h2.Driver').getDeclaredConstructor().newInstance()
oldDriver.connect(url, new Properties()).withCloseable { connection ->
    connection.createStatement().execute('CREATE TABLE T(id INT)')
}
checkRebuilt()

new RandomAccessFile(database, 'rw').withCloseable { file -> file.setLength(0) }
def statistics = step(project, 0, null, STATISTICS)
assert statistics.contains('no recorded dependencies') && warnings(statistics) == 0: statistics
def empty = step(project, 0, 5, 'clean', 'test')
assert warnings(empty) == 0: empty

def held = null
new org.h2.Driver().connect(url, new Properties()).withCloseable {
    held = step(project, 0, 5, '-Dcocounit.forcefailing=true', 'clean', 'test')
}
assert held.contains('WARNING: Cocounit'): held
assert held.contains('all tests are run') && !held.contains('no dependencies collected yet'): held
def beforeTests = held.substring(0, held.indexOf('T E S T S'))
assert beforeTests.split('WARNING: Cocounit', -1).length == 2: beforeTests
assert database.length() > 0
true
