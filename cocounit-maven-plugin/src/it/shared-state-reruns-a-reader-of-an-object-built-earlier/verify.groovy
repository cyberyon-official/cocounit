evaluate(new File(itDirectory, 'steps.groovy'))

// FirstTest builds the Service, SecondTest reuses it.
def checkReaderReruns = { String... options ->
    def project = installSharedState()
    def application = new File(project, 'application')
    String[] arguments = options.toList() + ['clean', 'test']
    step(application, 0, 3, arguments)
    step(application, 0, 0, arguments)
    editSharedState(application, 'B', 'return 1;', 'return Integer.parseInt("1");')
    step(application, 0, 2, arguments)
    assertSkipped(application, 'p.UnrelatedTest')
    step(application, 0, 0, arguments)
    editSharedState(application, 'Service', 'return value * 2;', 'return value + value;')
    step(application, 0, 2, arguments)
    assertSkipped(application, 'p.UnrelatedTest')
    project.deleteDir()
}

checkReaderReruns('-DtestSources=src/test/junit4', '-DjunitGroupId=junit', '-DjunitArtifactId=junit',
        '-DjunitVersion=4.13.2')
checkReaderReruns()

// SecondTest builds the Service first, then reuses it.
def application = new File(installSharedState(), 'application')
def allowNoTests = '-Dsurefire.failIfNoSpecifiedTests=false'
String[] both = ['-Dtest=FirstTest,SecondTest', allowNoTests, 'clean', 'test']
step(application, 0, 1, '-Dtest=SecondTest', allowNoTests, 'clean', 'test')
step(application, 0, 1, both)
editSharedState(application, 'B', 'return 1;', 'return Integer.parseInt("1");')
step(application, 0, 2, both)
editSharedState(application, 'B', 'return Integer.parseInt("1");', 'return 1;')
step(application, 0, 2, both)
step(application, 0, 0, both)
// Invoker fails a script whose value is not true or null.
true
