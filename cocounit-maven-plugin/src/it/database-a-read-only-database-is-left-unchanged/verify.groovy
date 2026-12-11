import java.nio.file.Files
import java.security.MessageDigest

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def held = new File(project, 'cocounit.mv.db.held')
def lock = new File(project, 'cocounit.lock.db')
def sha256 = { File file -> MessageDigest.getInstance('SHA-256').digest(file.bytes).encodeHex().toString() }
def assertLeftUnchanged = { String output, String hash, File file = database ->
    assert output.split('WARNING: Cocounit', -1).length == 2: output
    def warning = output.readLines().find { it.contains('WARNING: Cocounit') }
    assert warning.contains('read-only') && !warning.contains('deletes it'): warning
    assert sha256(file) == hash
    assert !Files.isWritable(file.toPath())
    assert !new File(file.parentFile, 'cocounit.mv.db.held').exists()
    assert !new File(file.parentFile, 'cocounit.lock.db').exists()
}
def assertAllTestsRun = { String output ->
    assert output.contains('all tests are run') && !output.contains('no dependencies collected yet'): output
}
def predict = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':predict'
step(project, 0, 5, 'clean', 'test')
assert !held.exists() && !lock.exists()
def hash = sha256(database)

def forceall = new File(sample('forceall'), 'cocounit.mv.db')
def lifecycle = new File(sample('cocounitlifecycle'), 'cocounit.mv.db')
def databases = [database, forceall, lifecycle]
[forceall, lifecycle].each { Files.copy(database.toPath(), it.toPath()) }
// Root writes a read-only file: the scenario would prove nothing.
databases.each { assert it.setWritable(false) && !it.canWrite() }
try {
    2.times {
        def output = step(project, 0, 5, 'clean', 'test')
        assertLeftUnchanged(output, hash)
        assertAllTestsRun(output)
    }
    def output = step(project, 0, null, 'compile', predict)
    assertLeftUnchanged(output, hash)
    assertAllTestsRun(output)
    output = step(project, 0, null, STATISTICS)
    assertLeftUnchanged(output, hash)
    assert !output.contains('no recorded dependencies'): output

    assertLeftUnchanged(step(project, 0, 5, '-Dcocounit.forceall=true', 'clean', 'test'), hash)
    assertLeftUnchanged(step(project, 0, null, '-Dcocounit.forceall=true', 'compile', predict), hash)
    assertLeftUnchanged(step(forceall.parentFile, 0, 2, '-Dcocounit.forceall=true', 'clean', 'test'), hash, forceall)
    assertLeftUnchanged(step(lifecycle.parentFile, 0, 4, '-Dcocounit.forceall=true', 'clean', 'cocounit:cocounit'),
            hash, lifecycle)
} finally {
    // Windows cannot delete a read-only file.
    databases.each { it.setWritable(true) }
}

// A permission entry denying write leaves canWrite true on Windows.
if (WINDOWS) {
    // Write rights only: the file stays readable and deletable.
    def deny = System.getProperty('user.name') + ':(WD,AD,WEA,WA)'
    assert ['icacls', database.path, '/deny', deny].execute().waitFor() == 0
    def output = step(project, 0, 5, 'clean', 'test')
    assertLeftUnchanged(output, hash)
    assertAllTestsRun(output)
    assertLeftUnchanged(step(project, 0, null, STATISTICS), hash)
}
true
