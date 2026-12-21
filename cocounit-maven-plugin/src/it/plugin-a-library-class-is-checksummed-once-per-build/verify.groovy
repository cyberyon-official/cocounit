import org.apache.maven.execution.DefaultMavenExecutionRequest
import org.apache.maven.execution.ExecutionListener
import pro.cyberyon.cocounit.Config
import pro.cyberyon.cocounit.hash.Hasher
import pro.cyberyon.cocounit.maven.DynamicSelectCocounitMojo

evaluate(new File(itDirectory, 'steps.groovy'))

// Surefire classes are missing from the Maven-side class path, which stops the check.
def debug = '-Dcocounit.xargs=dependencies.include.wellknown=true,dependencies.ignored.paths=/surefire/,' +
        'debug=true,debug.mode=SCREEN'
def mavenSide = { String output ->
    output.readLines().findResults { line ->
        def matcher = line =~ /Cocounit: Maven-side selection, checksums computed: (\d+) in \d+ ms/
        matcher.find() ? Integer.parseInt(matcher.group(1)) : null
    }
}

def project = sample('childrenpom')
// Without child1 in its dependencies, child2 builds alone.
def pom = new File(project, 'child2/pom.xml')
pom.setText(pom.getText('UTF-8').replaceFirst(/(?s)<dependencies>.*?<\/dependencies>/, ''), 'UTF-8')
// Both modules record the same JUnit classes.
['child1/src/test/java/p/CTest.java', 'child2/src/test/java/p/ATest.java'].each { path ->
    def test = new File(project, path)
    test.setText(test.getText('UTF-8').replace('public void test1() {',
            'public void test1() {\n        org.junit.Assert.assertTrue(true);'), 'UTF-8')
}
def surefire = '-DsurefireVersion=3.5.2'
step(project, 0, 7, surefire, debug, 'clean', 'test')

// Each recorded file as its segment path, name and checksum.
def recordedSql = '''WITH RECURSIVE Up(id, segments) AS (
        SELECT id, name FROM Segment WHERE parentId IS NULL
        UNION ALL SELECT s.id, u.segments || '/' || s.name FROM Segment s JOIN Up u ON s.parentId = u.id)
    SELECT u.segments || '/' || f.name || ' ' || c.value FROM Dependency d
    JOIN Checksum c ON c.id = d.checksumId JOIN File f ON f.id = c.fileId JOIN Up u ON u.id = f.segmentId'''
def libraryFiles = { String module ->
    query(new File(project, "$module/cocounit.mv.db"), recordedSql).findAll { !it.startsWith('module:') }
}
def recorded = libraryFiles('child1') + libraryFiles('child2')
def shared = libraryFiles('child1').intersect(libraryFiles('child2'))
assert !shared.isEmpty() && !recorded.any { it.contains('/surefire/') }: recorded

// Both builds start from the databases the first step left.
def full = new File(basedir, 'full')
def alone = new File(basedir, 'alone')
copyDirectory(project.toPath(), full.toPath())
copyDirectory(project.toPath(), alone.toPath())
def fullOutput = step(full, 0, 0, surefire, '-X', debug, 'test')
def counts = mavenSide(fullOutput)
assert counts.size() == 2 && counts[0] > 0: fullOutput
def aloneOutput = step(alone, 0, 0, surefire, '-X', debug, '-pl', 'child2', 'test')
def aloneCounts = mavenSide(aloneOutput)
println "Maven-side checksums computed: $counts in the build, $aloneCounts alone, ${shared.size()} shared"
// A skipped class proves the check read every recorded file.
assert selectionEntries(new File(full, 'child2')) == ['skipped p.ATest']
assert selectionEntries(new File(alone, 'child2')) == ['skipped p.ATest']
assert aloneCounts.size() == 1 && aloneCounts[0] - counts[1] == shared.size(): "$counts $aloneCounts, ${shared.size()} shared: $shared\n" +
        "${selectionEntries(new File(full, 'child2'))} ${selectionEntries(new File(alone, 'child2'))}\n" +
        "$fullOutput\n$aloneOutput"

// Step "parallel": two threads select what one thread selects.
def test = new File(project, 'child2/src/test/java/p/ATest.java')
test.setText(test.getText('UTF-8').replace('public class ATest {', 'public class ATest {\n    int added;'), 'UTF-8')
def parallel = new File(basedir, 'parallel')
copyDirectory(project.toPath(), parallel.toPath())
step(parallel, 0, null, surefire, '-T', '2', 'test')
step(project, 0, null, surefire, 'test')
['child1', 'child2'].each { String module ->
    assert selectionEntries(new File(parallel, module)) == selectionEntries(new File(project, module))
}
assert selectionEntries(new File(project, 'child2')).contains('affected p.ATest')

// Step "daemon": this JVM outlives the builds, as an mvnd daemon does.
def classFile = new File(basedir, 'daemon/Hasher.class')
classFile.parentFile.mkdirs()
classFile.bytes = Hasher.class.getResourceAsStream('Hasher.class').bytes
def externalForm = classFile.toURI().toURL().toExternalForm()
def computed = {
    def hasher = Config.createHasher(new Properties(), Hasher.class.classLoader)
    hasher.hashURL(externalForm)
    def matcher = hasher.describeChecksums() =~ /checksums computed: (\d+) in/
    assert matcher.find()
    Integer.parseInt(matcher.group(1))
}
def request = new DefaultMavenExecutionRequest()
request.executionListener = [sessionEnded: { event -> }] as ExecutionListener
try {
    DynamicSelectCocounitMojo.releaseAtSessionEnd(request)
    def checked = []
    checked << computed()
    checked << computed()
    request.executionListener.sessionEnded(null)
    checked << computed()
    assert checked == [1, 0, 1]
} finally {
    Hasher.forgetBuildChecksums()
}
true
