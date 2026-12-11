evaluate(new File(itDirectory, 'steps.groovy'))

// The class named by -Dbuilder builds; the other waits for it.
def checkReaderReruns = { String builder ->
    def project = installSharedState()
    def application = new File(project, 'application')
    String[] arguments = ['-DtestSources=src/test/concurrent', '-Dbuilder=' + builder,
            '-Djunit.jupiter.execution.parallel.enabled=true',
            '-Djunit.jupiter.execution.parallel.mode.classes.default=concurrent',
            '-Djunit.jupiter.execution.parallel.config.strategy=fixed',
            '-Djunit.jupiter.execution.parallel.config.fixed.parallelism=2', 'clean', 'test']
    step(application, 0, 2, arguments)
    editSharedState(application, 'B', 'return 1;', 'return Integer.parseInt("1");')
    step(application, 0, 2, arguments)
    project.deleteDir()
}

checkReaderReruns('p.FirstTest')
checkReaderReruns('p.SecondTest')
// Invoker fails a script whose value is not true or null.
true
