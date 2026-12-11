import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def sha256 = { File file -> MessageDigest.getInstance('SHA-256').digest(file.bytes).encodeHex().toString() }
def assertOff = { String output ->
    assert output.contains('WARNING: Cocounit cannot use') && output.contains('cannot be read'): output
    assert !output.contains('deletes it') && !output.contains('no dependencies collected yet'): output
    assert !output.contains('no recorded dependencies'): output
}
step(project, 0, 5, 'clean', 'test')
def hash = sha256(database)

def user = System.getProperty('user.name')
if (WINDOWS) {
    assert ['icacls', database.path, '/deny', user + ':(R)'].execute().waitFor() == 0
} else {
    // Root reads an unreadable file: the scenario would prove nothing.
    assert database.setReadable(false) && !database.canRead()
}
try {
    assertOff(step(project, 0, 5, 'clean', 'test'))
    assertOff(step(project, 0, null, STATISTICS))
    assertOff(step(project, 0, 5, '-Dcocounit.forceall=true', 'clean', 'test'))
} finally {
    if (WINDOWS) {
        assert ['icacls', database.path, '/remove:d', user].execute().waitFor() == 0
    } else {
        database.setReadable(true)
    }
}
assert sha256(database) == hash

// A link that leads nowhere: a junction on Windows.
def gone = new File(project, 'gone')
assert database.delete()
if (WINDOWS) {
    assert gone.mkdir()
    assert ['cmd', '/c', 'mklink', '/J', database.path, gone.path].execute().waitFor() == 0
    assert gone.delete()
} else {
    Files.createSymbolicLink(database.toPath(), gone.toPath())
}
def test = step(project, 0, 5, 'clean', 'test')
assertOff(test)
assert test.contains('no usable dependencies, all tests are run'): test
assertOff(step(project, 0, null, STATISTICS))
assert Files.exists(database.toPath(), LinkOption.NOFOLLOW_LINKS) && !gone.exists()

def readme = new File(itDirectory, '../../../README.md').getText('UTF-8')
assert readme.contains('denying read')
true
