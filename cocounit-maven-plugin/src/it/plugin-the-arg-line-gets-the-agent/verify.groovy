evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('argline')
step(project, 0, 1, 'clean', 'test')
true
