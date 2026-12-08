evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('parentdirtarget')
step(project, 0, 4, 'clean', 'test')
step(project, 0, 4, 'clean', 'test')
true
