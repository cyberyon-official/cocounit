evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-interface')
step(project, 0, 19, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
step(project, 0, 18, '-DmainSources=src/changed/java', 'clean', 'test')
true
