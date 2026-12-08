evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
step(project, 0, 11, '-DcocounitVersion=1.1.0', 'clean', 'test')
step(project, 0, 11, '-Dcocounit.forceall=true', 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 11)
true
