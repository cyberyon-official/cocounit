evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-parallel')
def a = new File(project, 'src/main/java/p/A.java')
step(project, 0, 2, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
def output = step(project, 0, null, 'clean', 'test')
assert output.contains('in p.ATest'): output
step(project, 0, 0, 'clean', 'test')
true
