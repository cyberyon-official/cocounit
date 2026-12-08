evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('childrenpom')
step(project, 0, 7, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
true
