evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-failing')
step(project, 1, 4, '-Dcocounit.forcefailing=true', 'clean', 'test')
step(project, 1, 2, '-Dcocounit.forcefailing=true', 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
true
