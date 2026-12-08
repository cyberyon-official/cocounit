evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
step(project, 0, 5, '-DreuseForks=false', 'clean', 'test')
step(project, 0, 0, '-DreuseForks=false', 'clean', 'test')
true
