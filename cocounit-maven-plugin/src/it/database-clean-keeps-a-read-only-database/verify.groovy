import java.nio.file.Files
import java.security.MessageDigest

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def lock = new File(project, 'cocounit.lock.db')
def trace = new File(project, 'cocounit.trace.db')
def sha256 = { File file -> MessageDigest.getInstance('SHA-256').digest(file.bytes).encodeHex().toString() }
def warnings = { String output -> output.readLines().findAll { it.contains('WARNING') && it.contains('Cocounit') } }

step(project, 0, 5, 'clean', 'test')
[lock, trace].each { it.setText('', 'UTF-8') }
def hash = sha256(database)
// Root writes a read-only file: the scenario would prove nothing.
assert database.setWritable(false) && !database.canWrite()
try {
    def output = step(project, 0, null, 'cocounit:clean')
    def kept = warnings(output)
    assert kept.size() == 1: output
    ['Cocounit keeps', 'read-only', 'clear its read-only attribute', 'remove the permission entry',
            'cocounit:clean again'].each { assert kept[0].contains(it): output }
    assert database.exists() && sha256(database) == hash && !Files.isWritable(database.toPath())
    assert !lock.exists() && !trace.exists()
} finally {
    // Windows cannot delete a read-only file.
    database.setWritable(true)
}

// The remedy the warning names lets clean delete it.
[lock, trace].each { it.setText('', 'UTF-8') }
def output = step(project, 0, null, 'cocounit:clean')
assert warnings(output).isEmpty(): output
assert project.list().findAll { it.startsWith('cocounit.') }.isEmpty()
true
