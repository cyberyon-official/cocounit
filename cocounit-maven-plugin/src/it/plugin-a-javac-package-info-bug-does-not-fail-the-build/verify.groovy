evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('javacbug')
step(project, 0, null, 'clean', 'test-compile')
step(project, 0, null, '-Pcocounit', 'test', 'clean', 'test-compile')
true
