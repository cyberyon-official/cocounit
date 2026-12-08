evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('lightcocounit')
// Cocounit sets useSystemClassLoader to true, with a warning.
String[] options = ['-DsurefireVersion=3.5.2', '-Dsurefire.useSystemClassLoader=false']
step(project, 0, 4, *options, 'clean', 'test')
step(project, 0, 0, *options, 'clean', 'test')
true
