evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
step(project, 0, null, 'install', '-pl', 'library', '-am')
step(new File(project, 'application'), 0, null, 'test')
def classes = statistics(project)
assert classes.contains('2 p.Shared'): classes
assert classes.every { !it.contains('org.junit') }: classes
true
