import pro.cyberyon.cocounit.data.Storer

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def dotCocounit = new File(project, 'application/.cocounit')
def shared = new File(project, 'library/src/main/java/p/Shared.java')
step(project, 0, 3, '-DforkCount=3', '-DreuseForks=false', 'clean', 'test')

def classpath = [GroovySystem, Storer].collect { new File(it.getProtectionDomain().getCodeSource().getLocation().toURI()).path }
def writer = new ProcessBuilder(System.getProperty('java.home') + '/bin/java', '-cp', classpath.join(File.pathSeparator),
        'groovy.ui.GroovyMain', new File(basedir, 'writer.groovy').path, dotCocounit.path).inheritIO().start()
assert writer.waitFor() == 42
assert new File(dotCocounit, 'cocounit.db-journal').exists()

shared.setText(shared.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
def output = step(project, 0, 2, 'clean', 'test')

assert !output.contains('WARNING: Cocounit'): output
assert dotCocounit.list().toList() == ['cocounit.db']
