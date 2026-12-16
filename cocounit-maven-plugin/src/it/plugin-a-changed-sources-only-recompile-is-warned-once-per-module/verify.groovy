evaluate(new File(itDirectory, 'steps.groovy'))

def warnings = { String output ->
    output.readLines().findAll { it.contains('useIncrementalCompilation') }
}

def project = sample('childrenpom')
def output = step(project, 0, null, 'clean', 'test')
assert warnings(output).isEmpty(): output

// One per child, none for the pom parent.
def lines = warnings(step(project, 0, null, '-Dmaven.compiler.useIncrementalCompilation=false', 'clean', 'test'))
assert lines.size() == 2: lines
lines.each { line ->
    assert line.contains('dependents') && line.contains('mvn clean'): line
}
true
