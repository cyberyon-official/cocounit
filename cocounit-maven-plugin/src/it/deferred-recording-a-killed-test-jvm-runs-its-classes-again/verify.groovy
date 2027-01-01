evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('deferred-recording')
def build = { int exitStatus, Integer tests, boolean isOn, String... options ->
    step(project, exitStatus, tests, '-DtestSources=src/test/killed', '-Dcocounit.methodselection=true',
            "-Dcocounit.deferredrecording=$isOn".toString(), *options, 'clean', 'test')
}
// BSecondTest kills the JVM while the record of AFirstTest waits.
def kill = { build(1, null, true, '-Dhold=true', '-Dcocounit.forceall=true') }
build(0, 4, true)

kill()
build(0, 4, true)
build(0, 0, true)

kill()
build(0, 4, false)
assert query(new File(project, 'cocounit.mv.db'), 'SELECT className FROM UnsavedRecord') == []
build(0, 0, false)
true
