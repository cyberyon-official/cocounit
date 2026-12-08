evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
// Surefire ignores excludes when tests are given explicitly.
// Only the Cocounit post-discovery filter can skip them.
String[] options = ['-Dtest=ATest,BTest', '-Dsurefire.failIfNoSpecifiedTests=false']
step(project, 0, 5, *options, 'clean', 'test')
step(project, 0, 0, *options, 'clean', 'test')
true
