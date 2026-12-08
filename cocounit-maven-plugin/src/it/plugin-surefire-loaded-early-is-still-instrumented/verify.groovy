evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('onechildcocounit')
step(project, 0, 7, 'clean', 'test')
step(project, 0, 4, 'clean', 'test')
true
