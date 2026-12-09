import java.nio.file.Files
import java.nio.file.StandardCopyOption

import pro.cyberyon.cocounit.data.Storer

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def database = new File(application, 'cocounit.mv.db')
def copy = new File(basedir, 'copy.mv.db')
def ratio = {
    Files.copy(database.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING)
    def url = 'jdbc:h2:file:' + copy.path.replaceFirst(/\.mv\.db$/, '') + ';IFEXISTS=TRUE'
    new org.h2.Driver().connect(url, new Properties()).withCloseable { connection ->
        connection.createStatement().execute('SHUTDOWN COMPACT')
    }
    database.length() / copy.length()
}
step(project, 0, 3, 'clean', 'test')

def classpath = [GroovySystem, Storer].collect { new File(it.getProtectionDomain().getCodeSource().getLocation().toURI()).path }
def writer = new ProcessBuilder(System.getProperty('java.home') + '/bin/java', '-cp', classpath.join(File.pathSeparator),
        'groovy.ui.GroovyMain', new File(basedir, 'writer.groovy').path, new File(application, '.cocounit').path)
        .inheritIO().start()
assert writer.waitFor() == 42
// The kill cut a compaction: the file is still sparse.
def killedRatio = ratio()
assert killedRatio > 1.25

def output = step(project, 0, 0, 'clean', 'test')

assert !output.contains('WARNING: Cocounit'): output
assert !new File(application, 'cocounit.mv.db.tempFile').exists()
assert !new File(application, 'cocounit.mv.db.newFile').exists()
// The build saves nothing: only its compaction gets this close.
def builtRatio = ratio()
assert builtRatio < 1.2
assert query(database, "SELECT COUNT(*) FROM Dependency JOIN Test ON Test.id = Dependency.testId" +
        " WHERE className = 'p.WriterTest'") == ['30000']
