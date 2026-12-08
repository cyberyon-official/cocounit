evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('lightcocounit')
step(project, 1, 0, '-DsurefireVersion=2.3', 'clean', 'test')
true
