import org.apache.maven.execution.DefaultMavenExecutionRequest
import org.apache.maven.execution.ExecutionListener
import pro.cyberyon.cocounit.data.RegData
import pro.cyberyon.cocounit.data.Storer
import pro.cyberyon.cocounit.maven.DynamicSelectCocounitMojo

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def rootDir = new File(application, '.cocounit')
def database = new File(application, 'cocounit.mv.db')
def lock = new File(application, 'cocounit.lock.db')
step(project, 0, 3, 'clean', 'test')

// This JVM outlives the builds, as an mvnd daemon does.
def ended = 0
def request = new DefaultMavenExecutionRequest()
request.executionListener = [sessionEnded: { event -> ended++ }] as ExecutionListener
try {
    DynamicSelectCocounitMojo.releaseAtSessionEnd(request)
    new Storer(rootDir).hold()
    assert lock.exists()
    // Under the hold, these saves leave the file sparse.
    def storer = new Storer(rootDir)
    3.times { int save ->
        def dependencies = (1..1000).collect { int i -> new RegData('file:/p/Dependency' + i + '.class', '' + save) }
        storer.save('p.HeldTest', '', dependencies as Set)
    }

    request.executionListener.sessionEnded(null)
    assert ended == 1
    assert !lock.exists()
    assert sizeOverCompacted(database) <= 1.5
    assert application.list().findAll { it.startsWith('cocounit') } == ['cocounit.mv.db']
} finally {
    Storer.release()
}

step(project, 0, 0, '-pl', 'application', 'clean')
assert !new File(application, 'target').exists()
assert database.exists()
// The root pom declares no Cocounit plugin.
step(project, 0, 0, '-pl', 'application', 'cocounit:clean')
assert !new File(application, 'cocounit.mv.db').exists()
true
