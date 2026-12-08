evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('forceall')
new File(project, '.cocounitrc').setText('force.all=true\n', 'UTF-8')
step(project, 0, 2, 'clean', 'test')
step(project, 0, 0, '-o', 'clean', 'test')
true
