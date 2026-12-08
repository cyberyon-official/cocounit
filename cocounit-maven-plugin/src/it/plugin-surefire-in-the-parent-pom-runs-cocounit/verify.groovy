evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('parentpom')
step(project, 0, 7, 'clean', 'test')
step(project, 0, 0, '-o', 'clean', 'test')
true
