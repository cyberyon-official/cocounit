evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('childrenpom')
// Only child1 sets hash.algorithm=MD5 and debug=true.
def pom = new File(project, 'child1/pom.xml')
pom.setText(pom.getText('UTF-8').replace('hash.algorithm=MD5,', 'hash.algorithm=MD5,debug=true'), 'UTF-8')
def mavenSide = { String output ->
    output.readLines().count { it.contains('Cocounit: Maven-side selection, checksums computed') }
}

def output = step(project, 0, 7, '-T', '2', '-X', 'clean', 'test')
assert mavenSide(output) == 1: output
output = step(project, 0, 0, '-T', '2', '-X', 'clean', 'test')
assert mavenSide(output) == 1: output
assertSkipped(new File(project, 'child1'), 'p.CTest')
assertSkipped(new File(project, 'child2'), 'p.ATest')
true
