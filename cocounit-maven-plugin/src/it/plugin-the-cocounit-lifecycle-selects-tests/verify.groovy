evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('cocounitlifecycle')
step(project, 0, 4, 'clean', 'cocounit:cocounit')
step(project, 0, 0, 'clean', 'cocounit:cocounit')
true
