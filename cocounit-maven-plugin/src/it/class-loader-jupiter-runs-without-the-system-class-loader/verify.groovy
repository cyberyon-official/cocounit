evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
// Cocounit sets useSystemClassLoader to true, with a warning.
step(project, 0, 5, '-Dsurefire.useSystemClassLoader=false', 'clean', 'test')
step(project, 0, 0, '-Dsurefire.useSystemClassLoader=false', 'clean', 'test')
true
