evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('onechildcocounit')
// child2 (with select) is built before child1 (without): no dependency orders them.
def parent = new File(project, 'pom.xml')
parent.setText(parent.getText('UTF-8').replace('<module>child1</module>\n    <module>child2</module>',
        '<module>child2</module>\n    <module>child1</module>'),'UTF-8')
def child2 = new File(project, 'child2/pom.xml')
child2.setText(child2.getText('UTF-8').replaceFirst(/(?s)\s*<dependencies>.*?<\/dependencies>/, ''), 'UTF-8')
step(project, 0, 7, 'clean', 'test')
assert !new File(project, 'child1/cocounit.mv.db').exists()
step(project, 0, 4, 'clean', 'test')
true
