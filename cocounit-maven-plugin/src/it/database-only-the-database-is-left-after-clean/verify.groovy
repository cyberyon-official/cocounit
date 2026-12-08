evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-failing')
def dotCocounit = new File(project, '.cocounit')
dotCocounit.mkdirs()
new File(dotCocounit, 'p.OldTest.clz').setText('old', 'UTF-8')

step(project, 0, 0, 'cocounit:clean', 'clean')
step(project, 1, 4, '-Dcocounit.forcefailing=true', 'clean', 'test')

assert dotCocounit.list().toList() == ['cocounit.db']
