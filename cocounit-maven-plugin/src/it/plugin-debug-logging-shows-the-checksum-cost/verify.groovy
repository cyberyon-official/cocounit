evaluate(new File(itDirectory, 'steps.groovy'))

def debug = '-Dcocounit.xargs=debug=true,debug.mode=SCREEN'
def counts = { String output, String selection ->
    output.readLines().findResults { line ->
        def matcher = line =~ /$selection, checksums computed: (\d+) in \d+ ms/
        matcher.find() ? Integer.parseInt(matcher.group(1)) : null
    }
}
def mavenSide = { String output -> counts(output, 'Cocounit: Maven-side selection') }
def testJvm = { String output -> counts(output, 'Test-JVM selection') }

def project = sample('junit5-jupiter')
// First build: nothing recorded, one test JVM per test class.
def output = step(project, 0, 5, '-X', debug, '-DreuseForks=false', 'clean', 'test')
assert mavenSide(output) == [0]: output
assert testJvm(output) == [0, 0]: output

def a = new File(project, 'src/main/java/p/A.java')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
output = step(project, 0, 3, '-X', debug, 'clean', 'test')
assert mavenSide(output).size() == 1 && mavenSide(output)[0] > 0: output
assert testJvm(output).size() == 1 && testJvm(output)[0] > 0: output
def report = new File(project, 'target/cocounit-selection.txt').readLines('UTF-8')
assert report.containsAll(['affected p.ATest', 'skipped p.BTest']): report

// No debug logging, no selection: no line.
[['clean', 'test'],
        ['-X', debug, '-DskipTests', 'clean', 'test'],
        ['-X', debug, '-Dcocounit.skipme=true', 'clean', 'test'],
        ['-X', debug + ',x.enabled=false', 'clean', 'test']].each { arguments ->
    output = step(project, 0, null, arguments as String[])
    assert !output.contains('checksums computed'): arguments
}

// JUnit 4.
project = sample('childrenpom')
def arguments = ['-DsurefireVersion=3.5.2', '-X', debug, 'clean', 'test'] as String[]
step(project, 0, null, arguments)
def test = new File(project, 'child2/src/test/java/p/ATest.java')
test.setText(test.getText('UTF-8').replace('public class ATest {', 'public class ATest {\n    int added;'), 'UTF-8')
output = step(project, 0, null, arguments)
assert mavenSide(output).size() == 2: output
// child1's test class is skipped on the Maven side: its JVM checks nothing.
assert testJvm(output).findAll { it > 0 }.size() == 1: output
true
