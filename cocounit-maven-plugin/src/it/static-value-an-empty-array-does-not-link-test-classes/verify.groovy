evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('static-value')
def sources = '-DtestSources=src/test/empty'
step(project, 0, 5, '-DcocounitVersion=2.1.0', sources, 'clean', 'test')
step(project, 0, 0, sources, 'clean', 'test')
def output = step(project, 0, 5, '-Dcocounit.forceall=true', sources, 'clean', 'test')
assert !output.contains('Announced is initialized'): output
output = step(project, 1, 3, '-DmainSources=src/changed/java', sources, 'clean', 'test')
assert !output.contains('Announced is initialized'): output
assert selectionEntries(project) == ['affected p.BTest', 'affected p.CFilledTest', 'affected p.CReplacedTest',
        'skipped p.AHoldTest', 'skipped p.UnrelatedTest']
true
