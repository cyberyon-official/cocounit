evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
// JUnit 5.3 cannot load post-discovery filters by ServiceLoader.
// Cocounit adds its filter when the discovery request is built.
String[] options = ['-DsurefireVersion=2.22.2', '-DjunitVersion=5.3.2', '-Dtest=ATest,BTest',
        '-Dsurefire.failIfNoSpecifiedTests=false']
// Surefire 2.22 skips BTest's @Nested class with explicit tests.
step(project, 0, 4, *options, 'clean', 'test')
step(project, 0, 0, *options, 'clean', 'test')
true
