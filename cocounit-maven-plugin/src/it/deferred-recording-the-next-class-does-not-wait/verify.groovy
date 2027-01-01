evaluate(new File(itDirectory, 'steps.groovy'))

def records = { File project ->
    query(new File(project, 'cocounit.mv.db'), 'SELECT DISTINCT className FROM Test' +
            ' JOIN Dependency ON Dependency.testId = Test.id ORDER BY className')
}
def on = ['-Dcocounit.deferredrecording=true', '-Dhold=true', 'clean', 'test']
def classes = ['p.AFirstTest', 'p.BSecondTest', 'p.ZLastTest']

// By default, BSecondTest finds the record of AFirstTest.
def byDefault = sample('deferred-recording')
step(byDefault, 0, 3, 'clean', 'test')
def help = step(byDefault, 0, null, 'cocounit:help', '-Ddetail=true', '-Dgoal=select')
assert help.contains('deferredrecording (Default: false)'): help
byDefault.deleteDir()

def junit5 = sample('deferred-recording')
// A class that waits for the save takes up to 10 s: a few of them outlast the save's 30 s of retries.
def waiting = (1..8).collect { "Many${it}Test".toString() }
waiting.each { name ->
    new File(junit5, "src/test/junit5/p/${name}.java").setText("package p;\n\nclass $name {\n\n" +
            "    @org.junit.jupiter.api.Test\n    void usesA() {\n" +
            "        org.junit.jupiter.api.Assertions.assertTrue(A.value() > 0);\n    }\n}\n", 'UTF-8')
}
def output = step(junit5, 0, 11, *on)
assert !output.contains('WARNING: Cocounit'): output
assert records(junit5) == (classes + waiting.collect { 'p.' + it }).sort()
junit5.deleteDir()

def junit4 = sample('deferred-recording')
output = step(junit4, 0, 3, '-DtestSources=src/test/junit4', '-DjunitGroupId=junit', '-DjunitArtifactId=junit',
        '-DjunitVersion=4.13.2', *on)
assert !output.contains('WARNING: Cocounit'): output
assert records(junit4) == classes
junit4.deleteDir()

def junit3 = sample('deferred-recording')
output = step(junit3, 0, 3, '-DtestSources=src/test/junit3', '-DjunitGroupId=junit', '-DjunitArtifactId=junit',
        '-DjunitVersion=3.8.2', '-DsurefireVersion=2.17', *on)
assert !output.contains('WARNING: Cocounit'): output
assert records(junit3) == classes
true
