evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
step(project, 0, 11, 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 11)
true
