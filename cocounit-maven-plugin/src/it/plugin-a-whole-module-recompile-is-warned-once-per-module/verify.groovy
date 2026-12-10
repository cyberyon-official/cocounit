evaluate(new File(itDirectory, 'steps.groovy'))

def warnings = { String output ->
    output.readLines().findAll { it.contains('Cocounit is designed for incremental compilation') }
}

def project = sample('childrenpom')
// One per child, none for the pom parent.
def lines = warnings(step(project, 0, null, 'clean', 'test'))
assert lines.size() == 2: lines
lines.each { line ->
    assert line.contains('useIncrementalCompilation') && line.contains('false') && line.contains('not recompiled'): line
}

def output = step(project, 0, null, '-Dmaven.compiler.useIncrementalCompilation=false', 'clean', 'test')
assert warnings(output).isEmpty(): output
true
