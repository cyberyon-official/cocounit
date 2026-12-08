evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def shared = new File(project, 'library/src/main/java/p/Shared.java')
def original = shared.getText('UTF-8')
// The module "library" has no test class.
def allowNoTests = '-Dsurefire.failIfNoSpecifiedTests=false'

step(project, 0, 3, 'clean', 'test')

shared.setText(original.replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 1, '-Dtest=ATest', allowNoTests, 'clean', 'test')
step(project, 0, 1, 'clean', 'test')

shared.setText(original.replace('return 1;', 'return 3;'), 'UTF-8')
step(project, 0, 1, '-Dtest=ATest', allowNoTests, 'clean', 'test')
step(project, 0, 1, '-Dtest=ATest,BTest', allowNoTests, 'clean', 'test')
// Invoker fails a script whose value is not true or null.
true
