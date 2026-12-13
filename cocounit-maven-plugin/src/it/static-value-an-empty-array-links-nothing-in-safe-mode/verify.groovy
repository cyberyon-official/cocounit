evaluate(new File(itDirectory, 'steps.groovy'))

def checkSelects = { int forkCount, String... expected ->
    def project = sample('static-value')
    String[] arguments = ['-DtestSources=src/test/empty', '-DforkCount=' + forkCount,
            '-Djunit.jupiter.execution.parallel.enabled=true',
            '-Dcocounit.xargs=debug=true,debug.mode=FILE', 'clean', 'test']
    step(project, 0, 5, arguments)
    def log = new File(project, '.cocounit/debug.log').getText('UTF-8')
    assert log.contains('keeping collected'): log
    String[] changedArguments = ['-DmainSources=src/changed/java'] + arguments.toList()
    step(project, 1, expected.count { it.startsWith('affected ') }, changedArguments)
    assert selectionEntries(project) == expected.toList()
    project.deleteDir()
}

// Two JVMs: one test plan per test class.
checkSelects(2, 'affected p.BTest', 'affected p.CFilledTest', 'affected p.CReplacedTest',
        'skipped p.AHoldTest', 'skipped p.UnrelatedTest')
// One test plan: safe mode gives UnrelatedTest all that BTest used.
checkSelects(1, 'affected p.BTest', 'affected p.CFilledTest', 'affected p.CReplacedTest',
        'affected p.UnrelatedTest', 'skipped p.AHoldTest')
true
