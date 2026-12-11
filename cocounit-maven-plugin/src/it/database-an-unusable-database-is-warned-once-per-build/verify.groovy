import java.security.MessageDigest

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def plugin = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion
def sha256 = { File file -> MessageDigest.getInstance('SHA-256').digest(file.bytes).encodeHex().toString() }
def warning = { String output, String cause ->
    assert output.split('WARNING: Cocounit cannot use', -1).length == 2: output
    assert output.readLines().find { it.contains('WARNING: Cocounit cannot use') }.contains(cause): output
}

// The cycle goal runs select twice: the forked one and the bound one.
assert database.mkdir()
warning(step(project, 0, 5, 'clean', plugin + ':cocounit'), 'directory')

assert database.delete()
step(project, 0, 5, 'clean', 'test')
def hash = sha256(database)
assert database.setWritable(false)
try {
    // Run as root, the file would stay writable.
    assert !database.canWrite()
    def output = step(project, 0, 5, plugin + ':predict', STATISTICS, 'test')
    warning(output, 'read-only')
    assert output.contains('no usable dependencies'): output
    assert !output.contains('no recorded dependencies') && !output.contains('no dependencies collected yet'): output
    assert sha256(database) == hash

    2.times {
        warning(step(project, 0, 5, 'clean', plugin + ':cocounit'), 'read-only')
        assert sha256(database) == hash
    }
} finally {
    // Windows cannot delete a read-only file.
    database.setWritable(true)
}
true
