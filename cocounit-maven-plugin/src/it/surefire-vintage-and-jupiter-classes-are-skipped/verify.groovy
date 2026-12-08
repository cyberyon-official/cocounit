evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-vintage')
step(project, 0, 4, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
true
