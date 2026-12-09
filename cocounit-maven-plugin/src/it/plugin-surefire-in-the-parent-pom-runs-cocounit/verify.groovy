evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('parentpom')
step(project, 0, 7, 'clean', 'test')
step(project, 0, 0, '-o', 'clean', 'test')
// The pom module has no test classes: select holds no file there.
assert !new File(project, 'cocounit.mv.db').exists()
true
