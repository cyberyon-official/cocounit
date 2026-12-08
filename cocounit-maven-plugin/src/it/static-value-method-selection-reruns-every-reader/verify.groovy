evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
String[] options = ['-Dcocounit.methodselection=true']
step(project, 0, 11, *options, 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 11, options)
true
