evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def resource = new File(project, 'src/test/resources/foo.class')
assert resource.parentFile.mkdirs()
resource.setText('fixture', 'UTF-8')
step(project, 0, null, 'clean', 'test')
// A genuine class file shipped as a test resource.
def classFile = new File(project, 'src/test/resources/fixtures/A.class')
assert classFile.parentFile.mkdirs()
classFile.bytes = new File(project, 'target/classes/p/A.class').bytes
def a = new File(project, 'src/main/java/p/A.java')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')

// A test output holding only resources proves no class gone.
def select = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':select'
def output = step(project, 0, null, 'clean', 'process-test-resources', select, STATISTICS)
def entries = selectionEntries(project)
assert entries.contains('affected p.ATest'): entries
assert entries.any { it.endsWith(' p.BTest') }: entries
assert ['p.ATest', 'p.BTest'].every { name ->
    output.readLines().any { it ==~ /\[INFO\] \d+ ${java.util.regex.Pattern.quote(name)}/ }
}: output

// A compiled test class also shipped as a test resource still proves a deleted class gone.
step(project, 0, null, 'clean', 'test')
def copied = new File(project, 'src/test/resources/p/ATest.class')
assert copied.parentFile.mkdirs()
copied.bytes = new File(project, 'target/test-classes/p/ATest.class').bytes
assert new File(project, 'src/test/java/p/BTest.java').delete()
a.setText(a.getText('UTF-8').replace('return 2;', 'return 3;'), 'UTF-8')
step(project, 0, null, 'clean', 'test')
assert selectionEntries(project) == ['affected p.ATest']
def lines = statistics(project)
assert lines.any { it.endsWith(' p.ATest') }: lines
assert lines.every { !it.endsWith(' p.BTest') }: lines
true
