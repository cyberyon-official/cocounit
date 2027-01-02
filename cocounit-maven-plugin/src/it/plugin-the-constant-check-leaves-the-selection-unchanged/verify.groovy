evaluate(new File(itDirectory, 'steps.groovy'))

def writeConstant = { File project, String value ->
    writeSource(project, 'src/main/java/p/K.java',
            "package p;\n\npublic class K {\n    public static final String NAME = \"$value\";\n}\n")
}
def assertSummary = { String output, String reason ->
    assert output.contains('Cocounit: ' + reason + ', all tests are run.'): output
}

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
writeConstant(project, 'first')
step(project, 0, 5, CHANGED_SOURCES_ONLY, 'test')
def recorded = database.bytes
writeConstant(project, 'second')
// Root writes a read-only file: the scenario would prove nothing.
assert database.setWritable(false) && !database.canWrite()
try {
    def output = step(project, 0, 5, CHANGED_SOURCES_ONLY, 'test')
    assert namedConstants(output) == []
    assert output.split('WARNING: Cocounit', -1).length == 2: output
    assertSummary(output, 'no usable dependencies')
    assert Arrays.equals(database.bytes, recorded)

    def predict = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':predict'
    assertSummary(step(project, 0, null, 'clean', predict), 'no usable dependencies')
    assert Arrays.equals(database.bytes, recorded)
} finally {
    // Windows cannot delete a read-only file.
    database.setWritable(true)
}
project.deleteDir()

project = sample('junit5-jupiter')
assert new File(project, 'src/test').deleteDir()
writeConstant(project, 'first')
def output = step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == []
assertSummary(output, 'no dependencies collected yet')
assert database.exists(): 'the constants of a module without tests are not stored'
def stored = database.bytes
output = step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == []
assertSummary(output, 'no dependencies collected yet')
assert Arrays.equals(database.bytes, stored)

writeConstant(project, 'second')
output = step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == ['p.K.NAME']: output
assertSummary(output, 'no dependencies collected yet')

def test = 'src/test/java/p/ATest.java'
writeSource(project, test, new File(itDirectory, 'samples/junit5-jupiter/' + test).getText('UTF-8'))
output = step(project, 0, 3, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == []
assertSummary(output, 'no dependencies collected yet')
project.deleteDir()

project = sample('junit5-jupiter')
assert new File(project, 'src/test').deleteDir()
writeConstant(project, 'first')
step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
writeSource(project, 'src/main/java/p/K.java', 'package p;\n\npublic class K {\n}\n')
output = step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == ['p.K.NAME']: output
// The removing build logs its summary before it stores the removal.
output = step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == []
assertSummary(output, 'no dependencies collected yet')
true
