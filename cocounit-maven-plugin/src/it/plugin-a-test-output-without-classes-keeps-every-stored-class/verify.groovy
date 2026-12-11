evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def resource = new File(project, 'src/test/resources/fixture.txt')
assert resource.parentFile.mkdirs()
resource.setText('fixture', 'UTF-8')
step(project, 0, null, 'clean', 'test')
def a = new File(project, 'src/main/java/p/A.java')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')

// A test output holding only a resource proves no class gone.
def select = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':select'
def output = step(project, 0, null, 'clean', 'process-test-resources', select, STATISTICS)
def entries = selectionEntries(project)
assert entries.contains('affected p.ATest'): entries
assert entries.any { it.endsWith(' p.BTest') }: entries
assert ['p.ATest', 'p.BTest'].every { name ->
    output.readLines().any { it ==~ /\[INFO\] \d+ ${java.util.regex.Pattern.quote(name)}/ }
}: output
true
