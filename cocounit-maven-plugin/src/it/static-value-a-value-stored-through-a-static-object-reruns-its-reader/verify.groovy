evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
step(project, 0, 8, '-DtestSources=src/test/stored', 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 8, '-DtestSources=src/test/stored')
true
