evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('cocounit-predict')
step(project, 0, 1, 'clean', 'test')
step(project, 0, 1, 'clean', 'test')
true
