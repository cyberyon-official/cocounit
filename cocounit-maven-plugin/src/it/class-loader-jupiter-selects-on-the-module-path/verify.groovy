evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-modular')
def a = new File(project, 'src/main/java/p/A.java')
step(project, 0, 5, 'clean', 'test')
step(project, 0, 0, 'clean', 'test')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 3, 'clean', 'test')
true
