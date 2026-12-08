evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('forceall')
step(project, 0, 2, '-Dcocounit.forceall=true', 'clean', 'test')
step(project, 0, 2, '-Dcocounit.forceall=true', '-o', 'clean', 'test')
true
