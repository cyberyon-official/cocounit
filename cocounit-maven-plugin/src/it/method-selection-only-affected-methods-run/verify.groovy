evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-methods')
def a = new File(project, 'src/main/java/p/A.java')
def b = new File(project, 'src/main/java/p/B.java')
step(project, 0, 5, '-Dcocounit.methodselection=true', 'clean', 'test')
step(project, 0, 0, '-Dcocounit.methodselection=true', 'clean', 'test')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 2, '-Dcocounit.methodselection=true', 'clean', 'test')
step(project, 0, 0, '-Dcocounit.methodselection=true', 'clean', 'test')
// usesB did not run after the change to A.
// Its saved dependencies must be kept.
b.setText(b.getText('UTF-8').replace('return 2;', 'return Integer.parseInt("2");'), 'UTF-8')
step(project, 0, 2, '-Dcocounit.methodselection=true', 'clean', 'test')
true
