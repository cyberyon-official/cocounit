evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('library-version')
step(project, 0, null, '-pl', 'library', 'clean', 'install')
step(project, 0, null, '-DlibraryVersion=2.0', '-Dgreeting=goodbye', '-pl', 'library', 'clean', 'install')
project.deleteDir()

// Records on 1.0, then builds on 2.0.
def upgrade = { int recorded, int exitStatus, int rerun, String... options ->
    def application = new File(sample('library-version'), 'application')
    step(application, 0, recorded, options)
    String[] arguments = ['-DlibraryVersion=2.0'] + options.toList()
    def output = step(application, exitStatus, rerun, arguments)
    assertSkipped(application, 'p.OtherTest')
    application.parentFile.deleteDir()
    output
}

def integration = upgrade(5, 0, 4, '-Dmaven.test.failure.ignore=true', 'verify')
assert integration.contains('ServiceIT.greets:'): integration
def junit4 = upgrade(3, 1, 2, '-Dtests=junit4', 'test')
assert junit4.contains('Tests run: 2, Failures: 2,'): junit4
// SameTest, and one of the two methods of ServiceTest.
def methods = upgrade(4, 1, 2, '-Dcocounit.methodselection=true', 'test')
assert methods.contains('ServiceTest.greets:'): methods
true
