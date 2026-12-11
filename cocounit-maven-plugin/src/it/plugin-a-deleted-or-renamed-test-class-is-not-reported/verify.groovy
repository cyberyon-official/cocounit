evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def tests = new File(project, 'src/test/java/p')
def a = new File(project, 'src/main/java/p/A.java')
step(project, 0, 5, '-Dcocounit.methodselection=true', 'clean', 'test')
// Only BTest depends on p.B.
assert statistics(project).any { it.endsWith(' p.B') }

// Deleted class: gone from the report and the count.
assert new File(tests, 'BTest.java').delete()
step(project, 0, 0, '-Dcocounit.methodselection=true', 'clean', 'test')
def output = step(project, 0, 0, '-Dcocounit.methodselection=true', 'clean', 'test')
assert selectionEntries(project) == ['skipped p.ATest']
assert output.contains('0 affected test classes to run, 1 test class not affected'): output

// Statistics agrees with the report.
def lines = statistics(project)
assert lines.every { !it.endsWith(' p.BTest') && !it.endsWith(' p.B') }: lines
assert lines.count { it.endsWith(' p.ATest') } == 1: lines

// Renamed class: runs once, then is selected as usual.
def aTest = new File(tests, 'ATest.java')
new File(tests, 'CTest.java').setText(aTest.getText('UTF-8').replace('ATest', 'CTest'), 'UTF-8')
assert aTest.delete()
// No recorded class is left in the test output.
def renamed = step(project, 0, null, 'clean', 'test-compile', STATISTICS)
assert renamed.contains('no recorded dependencies') && !renamed.contains('WARNING: Cocounit'): renamed
step(project, 0, 3, '-Dcocounit.methodselection=true', 'clean', 'test')
assert selectionEntries(project) == []
step(project, 0, 0, '-Dcocounit.methodselection=true', 'clean', 'test')
assert selectionEntries(project) == ['skipped p.CTest']
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 3, '-Dcocounit.methodselection=true', 'clean', 'test')
assert selectionEntries(project) == ['affected p.CTest']
true
