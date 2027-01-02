evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('deferred-recording')
def writeConstant = { String value ->
    writeSource(project, 'src/main/java/p/K.java',
            "package p;\n\npublic class K {\n    public static final String NAME = \"$value\";\n}\n")
}
def build = { int exitStatus, Integer tests, String... options ->
    namedConstants(step(project, exitStatus, tests, CHANGED_SOURCES_ONLY, '-DtestSources=src/test/killed',
            '-Dcocounit.deferredrecording=true', *options, 'test'))
}
writeConstant('first')
assert build(0, 4) == []
assert build(0, 0) == []

writeConstant('second')
// BSecondTest kills the JVM while the record of AFirstTest waits.
assert build(1, null, '-Dhold=true', '-Dcocounit.forceall=true') == ['p.K.NAME']
assert build(0, 4) == []
assert build(0, 0) == []
true
