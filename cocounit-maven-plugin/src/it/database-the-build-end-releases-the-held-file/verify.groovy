import org.apache.maven.execution.DefaultMavenExecutionRequest
import org.apache.maven.execution.ExecutionListener
import pro.cyberyon.cocounit.data.Storer
import pro.cyberyon.cocounit.maven.DynamicSelectCocounitMojo

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def lock = new File(application, 'cocounit.lock.db')
step(project, 0, 3, 'clean', 'test')

// This JVM outlives the builds, as an mvnd daemon does.
def ended = 0
def request = new DefaultMavenExecutionRequest()
request.executionListener = [sessionEnded: { event -> ended++ }] as ExecutionListener
try {
    DynamicSelectCocounitMojo.releaseAtSessionEnd(request)
    new Storer(new File(application, '.cocounit')).hold()
    assert lock.exists()

    request.executionListener.sessionEnded(null)
    assert ended == 1
    assert !lock.exists()
} finally {
    Storer.release()
}

// The root pom declares no Cocounit plugin.
step(project, 0, 0, '-pl', 'application', 'cocounit:clean')
assert !new File(application, 'cocounit.mv.db').exists()
