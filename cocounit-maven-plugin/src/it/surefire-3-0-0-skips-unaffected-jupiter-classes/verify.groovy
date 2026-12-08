evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
String[] options = ['-DsurefireVersion=3.0.0', '-DjunitVersion=5.9.3']
step(project, 0, 5, *options, 'clean', 'test')
step(project, 0, 0, *options, 'clean', 'test')
true
