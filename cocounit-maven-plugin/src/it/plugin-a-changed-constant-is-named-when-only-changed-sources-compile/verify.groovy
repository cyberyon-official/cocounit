evaluate(new File(itDirectory, 'steps.groovy'))

def writeK = { File project, String body ->
    writeSource(project, 'src/main/java/p/K.java', "package p;\n\npublic class K {\n$body\n}\n")
}
def writeFixture = { File project, String value ->
    writeSource(project, 'src/test/java/p/Fixture.java',
            "package p;\n\nclass Fixture {\n    static final String TEXT = \"$value\";\n}\n")
}
def name = { String value -> "public static final String NAME = \"$value\";\n" }
def count = 'public static final int COUNT = 1;\n'
def nested = 'public static class In {\n    public static final long Z = 1L;\n}\n'
def added = 'public static final int ADDED = 1;\n'

// A reads only K's constants: no test loads K.
def sampleWithConstants = {
    def project = sample('junit5-jupiter')
    def a = new File(project, 'src/main/java/p/A.java')
    a.setText(a.getText('UTF-8').replace('public class A {',
            'public class A {\n    static String constants() {\n        return K.NAME + K.COUNT + K.In.Z;\n    }\n'), 'UTF-8')
    writeK(project, name('first') + count + nested)
    writeFixture(project, 'first')
    project
}

def project = sampleWithConstants()
assert namedConstants(step(project, 0, 5, CHANGED_SOURCES_ONLY, 'test')) == []
assert namedConstants(step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')) == []

writeK(project, name('first') + count + nested + added)
assert namedConstants(step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')) == []

writeK(project, name('second') + count + nested + added)
def output = step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == ['p.K.NAME']: output
def warning = output.readLines().find { it.contains('p.K.NAME') }
assert warning.contains('old value') && warning.contains('skipped'): warning
assert selectionEntries(project) == ['skipped p.ATest', 'skipped p.BTest']

assert namedConstants(step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')) == []

writeK(project, 'public static final long COUNT = 1;\n' + added)
writeFixture(project, 'second')
output = step(project, 0, null, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == ['p.Fixture.TEXT', 'p.K$In.Z', 'p.K.COUNT', 'p.K.NAME']: output

assert new File(project, 'src/main/java/p/K.java').delete()
output = step(project, 0, null, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == ['p.K.ADDED', 'p.K.COUNT']: output
project.deleteDir()

project = sampleWithConstants()
step(project, 0, 5, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(step(project, 0, 0, CHANGED_SOURCES_ONLY, '-Dmaven.test.skip=true', 'clean', 'test')) == []
assert namedConstants(step(project, 0, null, CHANGED_SOURCES_ONLY, 'test')) == []
writeK(project, name('second') + count + nested)
assert namedConstants(step(project, 0, null, 'test')) == []
project.deleteDir()

// The released version stores no constant.
project = sampleWithConstants()
step(project, 0, 5, '-DcocounitVersion=2.1.1', 'test')
assert namedConstants(step(project, 0, 0, CHANGED_SOURCES_ONLY, 'test')) == []
writeK(project, name('second') + count + nested)
output = step(project, 0, null, CHANGED_SOURCES_ONLY, 'test')
assert namedConstants(output) == ['p.K.NAME']: output
true
