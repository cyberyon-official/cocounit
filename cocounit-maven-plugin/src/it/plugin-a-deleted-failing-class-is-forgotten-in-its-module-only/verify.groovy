evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('parentpom')
// In child2: -fae skips child2 after a child1 failure.
def fTest = new File(project, 'child2/src/test/java/p/FTest.java')
fTest.setText('package p;\n\nimport org.junit.Assert;\nimport org.junit.Test;\n\npublic class FTest {\n\n'
        + '    @Test\n    public void fails() {\n        Assert.fail();\n    }\n}\n', 'UTF-8')
step(project, 1, 8, '-Dcocounit.forcefailing=true', '-fae', 'clean', 'test')
step(project, 1, 1, '-Dcocounit.forcefailing=true', '-fae', '-o', 'clean', 'test')
assert selectionEntries(new File(project, 'child2')) == ['failing p.FTest', 'skipped p.ATest']

assert fTest.delete()
step(project, 0, 0, '-Dcocounit.forcefailing=true', '-fae', '-o', 'clean', 'test')
assert selectionEntries(new File(project, 'child1')) == ['skipped p.CTest']
assert selectionEntries(new File(project, 'child2')) == ['skipped p.ATest']
true
