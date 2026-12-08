evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('excludesdefault')
step(project, 0, 2, 'clean', 'test')
true
