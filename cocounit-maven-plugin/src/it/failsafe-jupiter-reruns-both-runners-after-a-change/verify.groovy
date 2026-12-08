evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-failsafe')
def a = new File(project, 'src/main/java/p/A.java')
def original = a.getText('UTF-8')
step(project, 0, 3, 'clean', 'verify')
step(project, 0, 0, 'clean', 'verify')
a.setText(original.replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 3, 'clean', 'verify')
step(project, 0, 0, 'clean', 'verify')
a.setText(original, 'UTF-8')
// Without clean, a later verify fails with NoClassDefFoundError.
step(project, 0, 0, 'clean')
true
