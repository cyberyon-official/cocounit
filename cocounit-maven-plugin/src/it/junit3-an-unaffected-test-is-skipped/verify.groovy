evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit3-notaffected')
step(project, 0, 1, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
true
