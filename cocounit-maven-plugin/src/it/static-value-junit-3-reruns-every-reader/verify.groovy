evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
String[] options = ['-DtestSources=src/test/junit3', '-DjunitGroupId=junit', '-DjunitArtifactId=junit',
        '-DjunitVersion=3.8.2', '-DsurefireVersion=2.17']
step(project, 0, 3, *options, 'clean', 'test')
checkOnlyUnrelatedTestIsSkipped(project, 3, options)
true
