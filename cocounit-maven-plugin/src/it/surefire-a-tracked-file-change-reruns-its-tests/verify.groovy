evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def readme = new File(project, 'README.txt')
def original = readme.getText('UTF-8')
step(project, 0, 5, 'clean', 'test')
readme.setText(original + '1', 'UTF-8')
step(project, 0, 5, '-Dcocounit.tracking=json,txt', 'clean', 'test')
step(project, 0, 0, '-Dcocounit.tracking=json,txt', 'clean', 'test')
readme.setText(original + '2', 'UTF-8')
// BTest reads README.txt.
step(project, 0, 2, '-Dcocounit.tracking=json,txt', 'clean', 'test')
// Other extensions: all tests run once, then README.txt is ignored.
step(project, 0, 5, '-Dcocounit.tracking=json', 'clean', 'test')
readme.setText(original + '3', 'UTF-8')
step(project, 0, 0, '-Dcocounit.tracking=json', 'clean', 'test')
true
