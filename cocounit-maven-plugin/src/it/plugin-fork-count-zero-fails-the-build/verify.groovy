evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('forkcount')
step(project, 1, 0, 'clean', 'test')
true
