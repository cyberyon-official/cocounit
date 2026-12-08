evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def before = step(project, 0, null, STATISTICS)
assert before.readLines().any { it.contains('run the tests first') }: before
new File(project, '.git').setText('gitdir: none', 'UTF-8')
step(project, 0, null, 'test')
def withoutGit = step(project, 0, null, STATISTICS)
assert statistics(project) == ['2 p.Shared', '1 p.ATest', '1 p.BTest', '1 p.DriverTest']
assert withoutGit.readLines().any { it ==~ /.*Cocounit cannot read Git, .*fatal: .*/ }: withoutGit
assert new File(project, '.git').delete()
git(project, 'init', '-q', '-b', 'main')
commit(project, 'library/src/main/java/p/Shared.java')
def option = step(project, 0, null, '-Dcocounit.commit=--output=stolen', STATISTICS)
assert option.readLines().any { it.contains('WARNING') && it.contains('Cocounit cannot read Git, ') }: option
assert !new File(project, 'stolen').exists()
true
