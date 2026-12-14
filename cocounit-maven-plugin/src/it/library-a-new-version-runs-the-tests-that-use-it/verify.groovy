import java.nio.file.Files

evaluate(new File(itDirectory, 'steps.groovy'))

// This repository holds Cocounit and the library, its tail the rest.
def shared = new File(localRepositoryPath.toString())
def tail = '-Dmaven.repo.local.tail=' + shared
localRepositoryPath = new File(basedir, 'repository')
def cocounit = 'pro/cyberyon/cocounit'
copyDirectory(new File(shared, cocounit).toPath(), new File(localRepositoryPath, cocounit).toPath())

def project = sample('library-version')
def application = new File(project, 'application')
def fork = '-DlibraryArtifact=library-version-test-fork'
def onTwo = '-DlibraryVersion=2.0'
step(project, 0, null, tail, '-pl', 'library', 'clean', 'install')
step(project, 0, null, tail, onTwo, '-Dgreeting=goodbye', '-pl', 'library', 'clean', 'install')
step(project, 0, null, tail, fork, '-pl', 'library', 'clean', 'install')

step(application, 0, 4, tail, '-DcocounitVersion=2.1.1', 'test')
step(application, 0, 0, tail, 'test')

def cleaned = new File(basedir, 'cleaned')
copyDirectory(project.toPath(), cleaned.toPath())
def predict = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':predict'
def unaffected = step(application, 0, null, tail, onTwo, predict).readLines().findAll { it.contains('NonAffected::') }
assert unaffected.size() == 1 && unaffected[0].endsWith(' p/OtherTest.java'): unaffected

def checkUsersFail = { File module, String... goals ->
    String[] arguments = [tail, onTwo] + goals.toList()
    def output = step(module, 1, 3, arguments)
    assert output.contains('Cocounit: 2 affected test classes to run, 1 test class not affected (skipped).'): output
    assert selectionEntries(module) == ['affected p.SameTest', 'affected p.ServiceTest', 'skipped p.OtherTest']
}
checkUsersFail(application, 'test')
checkUsersFail(new File(cleaned, 'application'), 'clean', 'test')

step(application, 0, 3, tail, 'test')
assertSkipped(application, 'p.OtherTest')
step(application, 0, 3, tail, fork, 'test')
assertSkipped(application, 'p.OtherTest')

def moved = new File(basedir, 'moved')
def movedRepository = new File(moved, 'repository')
moved.mkdirs()
Files.move(localRepositoryPath.toPath(), movedRepository.toPath())
Files.move(project.toPath(), new File(moved, 'project').toPath())
localRepositoryPath = movedRepository
step(new File(moved, 'project/application'), 0, 0, tail, fork, 'test')
true
