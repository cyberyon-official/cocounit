evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('reuseforkstrue')
step(project, 0, 1, 'clean', 'test')
true
