evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('failsafe-endtoend')
step(project, 0, 2, '-DsurefireVersion=2.17', 'clean', 'verify')
step(project, 0, 0, '-DsurefireVersion=2.17', 'clean', 'verify')
// Without clean, a later verify fails with NoClassDefFoundError.
step(project, 0, 0, '-DsurefireVersion=2.17', 'clean')
true
