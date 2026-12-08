evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('forcefailing')
step(project, 1, 2, '-Dcocounit.forcefailing=true', 'clean', 'test')
step(project, 1, 2, '-Dcocounit.forcefailing=true', '-o', 'clean', 'test')
true
