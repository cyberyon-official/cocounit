evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
String[] options = ['-DtestSources=src/test/junit4', '-DjunitGroupId=junit', '-DjunitArtifactId=junit',
        '-DjunitVersion=4.13.2']
step(project, 0, 3, *options, 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 3, options)
true
