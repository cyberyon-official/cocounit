evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('deferred-recording')
def database = new File(project, 'cocounit.mv.db')
def build = { int tests, String... options ->
    def output = step(project, 0, tests, '-DtestSources=src/test/plain', *options, 'clean', 'test')
    assert !output.contains('WARNING: Cocounit'): output
}
build(2, '-DcocounitVersion=2.1.1')
def earlier = database.bytes

build(0)
assert Arrays.equals(database.bytes, earlier): 'a build that saves nothing changed the file'
build(0, '-Dcocounit.deferredrecording=true')
def a = new File(project, 'src/main/java/p/A.java')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 3;'), 'UTF-8')
build(1, '-Dcocounit.deferredrecording=true')
assert selectionEntries(project) == ['affected p.ATest', 'skipped p.BTest']
true
