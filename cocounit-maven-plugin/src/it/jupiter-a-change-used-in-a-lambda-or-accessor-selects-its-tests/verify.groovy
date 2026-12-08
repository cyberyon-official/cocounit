evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-lambda')
step(project, 0, 10, 'clean', 'test')
step(project, 0, 9, '-DmainSources=src/changed/java', 'clean', 'test')
true
