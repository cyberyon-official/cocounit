evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('childrenpom')
// Only child1, built first, sets hash.algorithm=MD5.
step(project, 0, 7, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
// The agent also skips tests: only the report proves selection.
assertSkipped(new File(project, 'child1'), 'p.CTest')
assertSkipped(new File(project, 'child2'), 'p.ATest')
// selection.excludes no longer exists and is ignored.
step(project, 0, 7, '-Dcocounit.xargs=x.enabled=false,selection.excludes=p', 'clean', 'test')
true
