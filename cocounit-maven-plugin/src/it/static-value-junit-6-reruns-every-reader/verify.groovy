evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
String[] options = ['-DjunitVersion=6.0.3', '-DjavaVersion=17']
step(project, 0, 11, *options, 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 11, options)
true
