import pro.cyberyon.cocounit.data.Storer

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def database = new File(application, 'cocounit.mv.db')
def tempFile = new File(application, 'cocounit.mv.db.tempFile')
def dependencyCount = "SELECT COUNT(*) FROM Dependency JOIN Test ON Test.id = Dependency.testId" +
        " WHERE className = 'p.WriterTest'"
step(project, 0, 3, 'clean', 'test')

// JDI sits in tools.jar on Java 8, in jdk.jdi from 9.
def loader = JAVA_MAJOR == 8
        ? new URLClassLoader([new File(System.getProperty('java.home'), '../lib/tools.jar').toURI().toURL()] as URL[])
        : ClassLoader.systemClassLoader
def jdi = { String name -> loader.loadClass(name) }
// Only guards against a hang: a passing run never waits this long.
def timeout = 600000
def classpath = [GroovySystem, Storer].collect { new File(it.getProtectionDomain().getCodeSource().getLocation().toURI()).path }
for (mode in [[], ['hold']]) {
    def listen = jdi('com.sun.jdi.Bootstrap').virtualMachineManager().listeningConnectors()
            .find { it.name() == 'com.sun.jdi.SocketListen' }
    def arguments = listen.defaultArguments()
    arguments['port'].setValue('0')
    arguments['localAddress'].setValue('127.0.0.1')
    arguments['timeout'].setValue('' + timeout)
    def address = listen.startListening(arguments)
    def writer = new ProcessBuilder([System.getProperty('java.home') + '/bin/java',
            '-agentlib:jdwp=transport=dt_socket,server=n,suspend=y,address=127.0.0.1:' +
                    address.substring(address.lastIndexOf(':') + 1),
            '-cp', classpath.join(File.pathSeparator),
            'groovy.ui.GroovyMain', new File(basedir, 'writer.groovy').path, new File(application, '.cocounit').path] + mode)
            .inheritIO().start()
    def killed = false
    try {
        def vm = listen.accept(arguments)
        listen.stopListening(arguments)
        def requests = vm.eventRequestManager()
        def prepare = requests.createClassPrepareRequest()
        prepare.addClassFilter('org.h2.mvstore.RandomAccessStore')
        prepare.enable()
        def breakpoint = null
        vm.resume()
        while (!killed) {
            def events = vm.eventQueue().remove(timeout)
            assert events != null: mode
            for (event in events) {
                assert !jdi('com.sun.jdi.event.VMDeathEvent').isInstance(event): mode
                if (event.request() == prepare) {
                    // Entered after the closing commit, before the truncate.
                    def methods = event.referenceType().methodsByName('writeCleanShutdownMark')
                    assert methods.size() == 1: methods
                    breakpoint = requests.createBreakpointRequest(methods[0].location())
                    breakpoint.setSuspendPolicy(jdi('com.sun.jdi.request.EventRequest').SUSPEND_ALL)
                    breakpoint.enable()
                } else if (breakpoint != null && event.request() == breakpoint) {
                    // Only a full compaction has a temp file here.
                    // The hold pass resumes every compaction outside release.
                    killed = tempFile.exists() && (mode.empty || event.thread().frames()*.location()*.method()
                            .any { it.declaringType().name() == Storer.name && it.name() == 'release' })
                }
            }
            if (!killed) {
                events.resume()
            }
        }
    } finally {
        writer.destroyForcibly()
        writer.waitFor()
    }
    assert tempFile.exists(): mode
    // H2 damages a killed file compacted in its recovering session.
    def killedCopy = new File(basedir, 'killed.mv.db')
    java.nio.file.Files.copy(database.toPath(), killedCopy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    assert query(killedCopy, dependencyCount) == ['30000']: mode
    // The kill cut a compaction: the file is still sparse.
    // The raw file: closing the queried copy compacts it by the clock.
    sizeOverCompacted(killedCopy)
    def killedRatio = database.length() / new File(basedir, 'copy.mv.db').length()
    assert killedRatio > 1.25: mode

    def output = step(project, 0, 0, 'clean', 'test')

    assert !output.contains('WARNING: Cocounit'): output
    assert !tempFile.exists()
    assert !new File(application, 'cocounit.mv.db.newFile').exists()
    // The build saves nothing: only its compaction gets this close.
    def builtRatio = sizeOverCompacted(database)
    assert builtRatio < 1.2: mode
    assert query(database, dependencyCount) == ['30000']: mode
}
true
