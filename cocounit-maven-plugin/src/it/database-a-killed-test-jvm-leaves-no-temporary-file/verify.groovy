evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def source = new File(project, 'src/main/java/p/A.java')
def temporary = new File(basedir, 'temporary')
temporary.mkdirs()
step(project, 0, 5, 'clean', 'test')

source.setText(source.getText('UTF-8').replace('return 1;', 'Runtime.getRuntime().halt(1); return 1;'), 'UTF-8')
step(project, 1, 0, '-DargLine=-Djava.io.tmpdir=' + temporary, 'clean', 'test')

assert temporary.list().findAll { it.startsWith('sqlite-') } == []
