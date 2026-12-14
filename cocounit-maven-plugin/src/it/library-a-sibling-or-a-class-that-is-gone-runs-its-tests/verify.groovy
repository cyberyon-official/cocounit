evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('library-version')
def application = new File(project, 'application')
def goodbye = '-Dgreeting=goodbye'
def onTwo = '-DlibraryVersion=2.0'
step(project, 0, 5, 'install')
step(application, 0, 0, 'test')
step(project, 0, 0, 'test')
step(project, 1, 3, onTwo, goodbye, 'package')
assertSkipped(application, 'p.OtherTest')

// LoaderTest's jar is never on the class path.
def fork = 'library-version-test-fork'
step(project, 0, null, onTwo, goodbye, '-pl', 'library', 'clean', 'install')
step(project, 0, null, '-DlibraryVersion=2.1', '-pl', 'library', 'clean', 'install')
step(project, 0, null, '-DlibraryArtifact=' + fork, '-pl', 'library', 'clean', 'install')
def loadedJar = '-DloadedJar=' + localRepositoryPath + "/pro/cyberyon/cocounit/$fork/1.0/$fork-1.0.jar"
project.deleteDir()

def reflection = { File module, int exitStatus, Integer tests, String... options ->
    String[] arguments = ['-Dtests=reflection', loadedJar] + options.toList()
    step(module, exitStatus, tests, arguments)
}
sample('library-version')
reflection(application, 0, 3, 'test')
reflection(application, 0, 0, 'test')
reflection(application, 1, 1, onTwo, 'test')
assert selectionEntries(application).contains('affected p.ExtraTest')
// 1.0 gives the recorded class again, 2.1 another jar's.
['1.0', '2.1'].each { version ->
    def copy = new File(basedir, 'on-' + version)
    copyDirectory(project.toPath(), copy.toPath())
    def module = new File(copy, 'application')
    reflection(module, 0, 1, '-DlibraryVersion=' + version, 'test')
    assert selectionEntries(module).contains('affected p.ExtraTest')
}
project.deleteDir()

// Never installed: only a build of the library gives it.
sample('library-version')
def onThree = '-DlibraryVersion=3.0'
reflection(project, 0, 3, onThree, 'test')
def predict = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':predict'
def prediction = reflection(project, 0, null, '-o', onThree, predict)
assert prediction =~ /(?s)Cocounit cannot resolve every dependency.*library-version-test-library:jar:3\.0/: prediction
assert selectionEntries(application).contains('affected p.ExtraTest')
// LoaderTest too: no class path entry gives Greeter any more.
reflection(project, 1, 2, onThree, '-DwithoutLibrary', 'test')
assert selectionEntries(application).contains('affected p.ExtraTest')
true
