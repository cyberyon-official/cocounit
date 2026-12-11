import java.security.MessageDigest

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def held = new File(project, 'cocounit.mv.db.held')
def lock = new File(project, 'cocounit.lock.db')
def sha256 = { MessageDigest.getInstance('SHA-256').digest(database.bytes).encodeHex().toString() }
def assertLeftUnchanged = { String output, String hash ->
    assert output.split('WARNING: Cocounit', -1).length == 2: output
    def warning = output.readLines().find { it.contains('WARNING: Cocounit') }
    assert warning.contains('read-only') && !warning.contains('deletes it'): warning
    assert sha256() == hash
    assert !database.canWrite()
    assert !held.exists() && !lock.exists()
}
step(project, 0, 5, 'clean', 'test')
assert !held.exists() && !lock.exists()
def hash = sha256()

// Root writes a read-only file: the scenario would prove nothing.
assert database.setWritable(false) && !database.canWrite()
try {
    2.times { assertLeftUnchanged(step(project, 0, 5, 'clean', 'test'), hash) }
    assertLeftUnchanged(step(project, 0, null, STATISTICS), hash)
} finally {
    database.setWritable(true)
}
true
