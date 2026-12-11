import pro.cyberyon.cocounit.data.Storer

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def database = new File(application, 'cocounit.mv.db')
step(project, 0, 3, 'clean', 'test')

def classpath = [GroovySystem, Storer].collect { new File(it.getProtectionDomain().getCodeSource().getLocation().toURI()).path }
// The hold pass is halted in the build-end release.
for (mode in [[], ['hold']]) {
    def writer = new ProcessBuilder([System.getProperty('java.home') + '/bin/java', '-cp', classpath.join(File.pathSeparator),
            'groovy.ui.GroovyMain', new File(basedir, 'writer.groovy').path, new File(application, '.cocounit').path] + mode)
            .inheritIO().start()
    assert writer.waitFor() == 42: mode
    // The kill cut a compaction: the file is still sparse.
    def killedRatio = sizeOverCompacted(database)
    assert killedRatio > 1.25: mode

    def output = step(project, 0, 0, 'clean', 'test')

    assert !output.contains('WARNING: Cocounit'): output
    assert !new File(application, 'cocounit.mv.db.tempFile').exists()
    assert !new File(application, 'cocounit.mv.db.newFile').exists()
    // The build saves nothing: only its compaction gets this close.
    def builtRatio = sizeOverCompacted(database)
    assert builtRatio < 1.2: mode
    assert query(database, "SELECT COUNT(*) FROM Dependency JOIN Test ON Test.id = Dependency.testId" +
            " WHERE className = 'p.WriterTest'") == ['30000']
}
true
