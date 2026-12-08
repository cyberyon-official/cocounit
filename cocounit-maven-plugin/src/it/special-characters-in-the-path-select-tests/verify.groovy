evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample("it's a&b=c,d")
def aTest = new File(project, 'src/test/java/p/ATest.java')
// On Linux, Surefire 2.22.2 fails on the apostrophe.
step(project, 0, 4, '-DsurefireVersion=3.5.2', 'clean', 'test')
step(project, 0, 0, '-DsurefireVersion=3.5.2', 'clean', 'test')
aTest.setText(aTest.getText('UTF-8').replace('ATest {', 'ATest { int field;'), 'UTF-8')
step(project, 0, 2, '-DsurefireVersion=3.5.2', 'clean', 'test')
true
