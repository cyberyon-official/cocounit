evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
step(project, 0, 2, '-DtestSources=src/test/counter', 'clean', 'test')
step(project, 0, 1, '-DtestSources=src/test/counter-changed', 'clean', 'test')
assertSkipped(project, 'p.LaterTest')
true
