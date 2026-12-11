import pro.cyberyon.cocounit.data.Storer

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def lock = new File(application, 'cocounit.lock.db')
def shared = new File(project, 'library/src/main/java/p/Shared.java')
// One test JVM: the kill below is the scenario.
step(project, 0, 3, 'clean', 'test')

def classpath = [GroovySystem, Storer].collect { new File(it.getProtectionDomain().getCodeSource().getLocation().toURI()).path }
def writer = new ProcessBuilder(System.getProperty('java.home') + '/bin/java', '-cp', classpath.join(File.pathSeparator),
        'groovy.ui.GroovyMain', new File(basedir, 'writer.groovy').path, new File(application, '.cocounit').path)
        .inheritIO().start()
assert writer.waitFor() == 42
assert lock.exists()

shared.setText(shared.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
def output = step(project, 0, 2, 'clean', 'test')

assert !output.contains('WARNING: Cocounit'): output
assert !lock.exists()
true
