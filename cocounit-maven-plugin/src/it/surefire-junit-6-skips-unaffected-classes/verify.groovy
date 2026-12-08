evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
String[] options = ['-DjunitVersion=6.0.3', '-DjavaVersion=17']
step(project, 0, 5, *options, 'clean', 'test')
step(project, 0, 0, *options, 'clean', 'test')
true
