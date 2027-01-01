import pro.cyberyon.cocounit.Config

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('deferred-recording')
def data = new File(project, 'data.txt')
// From Java 24, no file a test reads is recorded (JEP 486).
def isTracked = JAVA_MAJOR < 24
def options = ['-DtestSources=src/test/rewritten', '-Dcocounit.deferredrecording=true'] +
        (isTracked ? ['-Dcocounit.tracking=txt'] : []) + ['clean', 'test']
def checksums = { String name ->
    query(new File(project, 'cocounit.mv.db'), 'SELECT Checksum.value FROM Test' +
            ' JOIN Dependency ON Dependency.testId = Test.id JOIN Checksum ON Checksum.id = Dependency.checksumId' +
            " JOIN File ON File.id = Checksum.fileId WHERE Test.className = 'p.BSecondTest' AND File.name = '$name'")
}
def hasherOptions = new Properties()
hasherOptions.setProperty(Config.DEPENDENCIES_NIO_N, 'txt')
def original = Config.createHasher(hasherOptions, null).hashURL(data.toURI().toURL().toExternalForm())

def output = step(project, 0, 3, *options)
assert !output.contains('WARNING: Cocounit'): output
assert data.getText('UTF-8') == 'rewritten'
// Only a checksum computed after CThirdTest rewrote the file has this prefix.
assert checksums('A.class').collect { it.startsWith('rewritten:') } == [true]
if (isTracked) {
    assert checksums('data.txt') == [original]
}

step(project, 0, 1, *options)
assert selectionEntries(project).contains('affected p.BSecondTest')
true
