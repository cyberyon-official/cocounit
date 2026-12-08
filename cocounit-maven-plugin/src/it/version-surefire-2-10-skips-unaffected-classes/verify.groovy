evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('lightcocounit')
step(project, 0, 4, '-DsurefireVersion=2.10', 'clean', 'test')
step(project, 0, 0, '-DsurefireVersion=2.10', 'clean', 'test')
true
