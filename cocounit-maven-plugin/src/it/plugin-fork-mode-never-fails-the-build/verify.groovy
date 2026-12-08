evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('forkmode')
step(project, 1, 0, 'clean', 'test')
true
