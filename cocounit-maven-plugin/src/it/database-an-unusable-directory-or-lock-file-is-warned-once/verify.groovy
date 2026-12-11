import java.nio.file.Files
import java.security.MessageDigest

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def lock = new File(project, 'cocounit.lock.db')
def user = System.getProperty('user.name')
def sha256 = { File file -> MessageDigest.getInstance('SHA-256').digest(file.bytes).encodeHex().toString() }
def listing = { project.list().findAll { it != 'target' }.sort() }
// The test JVM would warn after T E S T S.
def warnedOnceByMaven = { String output, String cause ->
    assert output.split('WARNING: Cocounit cannot use', -1).length == 2: output
    def line = output.readLines().find { it.contains('WARNING: Cocounit cannot use') }
    assert line.contains(File.separator + project.name + File.separator + database.name) && line.contains(cause): output
    assert output.indexOf(line) < output.indexOf('T E S T S'): output
}
def testWithoutFileCreation = {
    if (WINDOWS) {
        assert ['icacls', project.path, '/deny', user + ':(WD,AD)'].execute().waitFor() == 0
    } else {
        project.setWritable(false)
    }
    try {
        // Root creates files anyway: the scenario would prove nothing.
        assert !Files.isWritable(project.toPath())
        warnedOnceByMaven(step(project, 0, 5, 'test'), 'refuses new files')
    } finally {
        if (WINDOWS) {
            assert ['icacls', project.path, '/remove:d', user].execute().waitFor() == 0
        } else {
            project.setWritable(true)
        }
    }
}

step(project, 0, 5, 'clean', 'test')
def files = listing()
def hash = sha256(database)
testWithoutFileCreation()
assert listing() == files && sha256(database) == hash

assert database.delete()
files = listing()
testWithoutFileCreation()
assert listing() == files && !database.exists()

step(project, 0, 5, 'clean', 'test')
lock.text = 'stray'
files = listing()
hash = sha256(database)
if (WINDOWS) {
    assert ['icacls', lock.path, '/deny', user + ':(R)'].execute().waitFor() == 0
} else {
    lock.setReadable(false)
}
try {
    // Root reads an unreadable file: the scenario would prove nothing.
    assert !Files.isReadable(lock.toPath())
    warnedOnceByMaven(step(project, 0, 5, 'test'), 'lock file cannot be read')
} finally {
    if (WINDOWS) {
        assert ['icacls', lock.path, '/remove:d', user].execute().waitFor() == 0
    } else {
        lock.setReadable(true)
    }
}
assert lock.text == 'stray' && sha256(database) == hash && listing() == files
true
